import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import vm from 'node:vm';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const source = readFileSync(join(root, 'src', 'popup', 'popup.js'), 'utf8');
const html = readFileSync(join(root, 'src', 'popup', 'popup.html'), 'utf8');
const plain = (value) => JSON.parse(JSON.stringify(value));

function makeElement() {
  const listeners = new Map();
  const classes = new Set();
  return {
    textContent: '',
    className: '',
    disabled: false,
    checked: false,
    href: '',
    classList: {
      add: (name) => classes.add(name),
      remove: (name) => classes.delete(name),
      contains: (name) => classes.has(name),
    },
    addEventListener(type, fn) {
      if (!listeners.has(type)) listeners.set(type, []);
      listeners.get(type).push(fn);
    },
    dispatch(type) {
      for (const fn of listeners.get(type) || []) fn();
    },
  };
}

function loadPopup({
  activeTabUrl = 'https://example.com/page',
  storage = {},
  sendResponse = { status: 'ok', message: 'Sent to PakGrab.' },
  storageGetError = false,
} = {}) {
  const ids = ['downloadBtn', 'status', 'page', 'installBox', 'installLink', 'installMessage', 'captureToggle'];
  const elements = Object.fromEntries(ids.map((id) => [id, makeElement()]));
  const storageData = { ...storage };
  const storageSets = [];
  const messages = [];
  const chrome = {
    runtime: {
      lastError: null,
      sendMessage(message, callback) {
        messages.push(message);
        callback(sendResponse);
      },
    },
    tabs: {
      query(query, callback) {
        callback([{ url: activeTabUrl }]);
      },
    },
    storage: {
      local: {
        get(defaults, callback) {
          if (storageGetError) {
            chrome.runtime.lastError = { message: 'storage unavailable' };
            callback(undefined);
            chrome.runtime.lastError = null;
            return;
          }
          callback({ ...defaults, ...storageData });
        },
        set(values, callback) {
          Object.assign(storageData, values);
          storageSets.push(values);
          if (callback) callback();
        },
      },
    },
  };
  vm.runInNewContext(source, {
    chrome,
    URL,
    document: { getElementById: (id) => elements[id] || null },
    console,
  });
  return { elements, storageData, storageSets, messages };
}

test('popup html includes the capture toggle', () => {
  assert.match(html, /id="captureToggle"/);
  assert.match(html, /Capture browser downloads/);
  assert.match(html, /browser keeps the download/);
});

test('capture toggle is on by default and persists changes', () => {
  const popup = loadPopup();
  assert.equal(popup.elements.captureToggle.checked, true);

  popup.elements.captureToggle.checked = false;
  popup.elements.captureToggle.dispatch('change');
  assert.deepEqual(plain(popup.storageSets), [{ captureDownloads: false }]);
  assert.equal(popup.storageData.captureDownloads, false);
  assert.match(popup.elements.status.textContent, /stay in the browser/);

  popup.elements.captureToggle.checked = true;
  popup.elements.captureToggle.dispatch('change');
  assert.deepEqual(plain(popup.storageSets.at(-1)), { captureDownloads: true });
  assert.match(popup.elements.status.textContent, /sent to PakGrab/);
});

test('capture toggle respects a stored off value', () => {
  const popup = loadPopup({ storage: { captureDownloads: false } });
  assert.equal(popup.elements.captureToggle.checked, false);
});

test('popup download button sends the active page link', () => {
  const popup = loadPopup();
  assert.equal(popup.elements.page.textContent, 'https://example.com/page');
  popup.elements.downloadBtn.dispatch('click');
  assert.deepEqual(plain(popup.messages), [{ action: 'download', url: 'https://example.com/page' }]);
  assert.equal(popup.elements.status.textContent, 'Sent to PakGrab.');
  assert.equal(popup.elements.status.className, 'ok');
  assert.equal(popup.elements.downloadBtn.disabled, false);
});

test('popup shows install help when the desktop app is not running', () => {
  const popup = loadPopup({
    sendResponse: { status: 'not_running', message: 'PakGrab is not running. Open it and try again.' },
  });
  popup.elements.downloadBtn.dispatch('click');
  assert.equal(popup.elements.status.textContent, 'PakGrab is not running. Open it and try again.');
  assert.equal(popup.elements.status.className, 'error');
  assert.equal(popup.elements.installBox.classList.contains('show'), true);
});

test('popup disables download on non-http pages', () => {
  const popup = loadPopup({ activeTabUrl: 'file:///etc/passwd' });
  assert.equal(popup.elements.downloadBtn.disabled, true);
  assert.equal(popup.elements.page.textContent, 'file:///etc/passwd');
});
