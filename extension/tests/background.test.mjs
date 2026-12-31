import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import vm from 'node:vm';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const source = readFileSync(join(root, 'src', 'background.js'), 'utf8');
const plain = (value) => JSON.parse(JSON.stringify(value));

function loadBackground({
  nativeHandler,
  lastErrorMessage = null,
  storage = {},
  cancelErrorMessage = null,
} = {}) {
  const listeners = [];
  const nativeCalls = [];
  const tabsCreated = [];
  const downloadCreatedListeners = [];
  const downloadChangedListeners = [];
  const cancelled = [];
  const erased = [];
  const storageData = { ...storage };
  const storageSets = [];
  const chrome = {
    runtime: {
      id: 'test-extension-id',
      lastError: null,
      onMessage: { addListener: (fn) => listeners.push(fn) },
      getManifest: () => ({ version: '0.1.0' }),
      sendNativeMessage: (host, message, callback) => {
        nativeCalls.push({ host, message });
        if (lastErrorMessage) {
          chrome.runtime.lastError = { message: lastErrorMessage };
          callback(undefined);
          chrome.runtime.lastError = null;
          return;
        }
        const response = nativeHandler ? nativeHandler(message) : { status: 'ok', message: 'Sent to PakGrab.' };
        callback(response);
      },
    },
    tabs: { create: (options) => tabsCreated.push(options) },
    downloads: {
      onCreated: { addListener: (fn) => downloadCreatedListeners.push(fn) },
      onChanged: { addListener: (fn) => downloadChangedListeners.push(fn) },
      cancel: (id, callback) => {
        cancelled.push(id);
        if (cancelErrorMessage) {
          chrome.runtime.lastError = { message: cancelErrorMessage };
          if (callback) callback();
          chrome.runtime.lastError = null;
          return;
        }
        if (callback) callback();
      },
      erase: (query, callback) => {
        erased.push(query);
        if (callback) callback();
      },
    },
    storage: {
      local: {
        get: (defaults, callback) => {
          const result = typeof defaults === 'object' && defaults !== null
            ? { ...defaults, ...storageData }
            : { ...storageData };
          callback(result);
        },
        set: (values, callback) => {
          Object.assign(storageData, values);
          storageSets.push(values);
          if (callback) callback();
        },
      },
    },
  };
  vm.runInNewContext(source, { chrome, URL, console, setTimeout, clearTimeout });
  assert.equal(listeners.length, 1);

  const send = (message, sender = { id: 'test-extension-id' }) => {
    let response;
    let async = false;
    const returned = listeners[0](message, sender, (value) => {
      response = value;
    });
    if (returned === true) async = true;
    return { response, async };
  };
  const emitDownloadCreated = (item) => {
    for (const fn of downloadCreatedListeners) fn(item);
  };
  const emitDownloadChanged = (delta) => {
    for (const fn of downloadChangedListeners) fn(delta);
  };
  return {
    send,
    nativeCalls,
    tabsCreated,
    cancelled,
    erased,
    storageData,
    storageSets,
    emitDownloadCreated,
    emitDownloadChanged,
  };
}

test('valid homepage URL is sent to the native host', () => {
  const { send, nativeCalls } = loadBackground();
  const { response, async } = send({ action: 'download', url: 'https://example.com/watch?v=1&token=secret' });
  assert.equal(async, true);
  assert.equal(response.status, 'ok');
  assert.equal(response.message, 'Sent to PakGrab.');
  assert.equal(nativeCalls.length, 1);
  assert.equal(nativeCalls[0].host, 'com.umairdevus.pakgrab');
  assert.equal(nativeCalls[0].message.action, 'download');
  assert.equal(nativeCalls[0].message.url, 'https://example.com/watch?v=1&token=secret');
  assert.equal('mode' in nativeCalls[0].message, false);
});

test('download messages forward mode, referrer and filename when valid', () => {
  const env = loadBackground();
  assert.equal(
    env.send({
      action: 'download',
      url: ' https://example.com/files/a.zip ',
      mode: 'file',
      referrer: 'https://example.com/page',
      filename: 'a.zip',
    }).response.status,
    'ok',
  );
  assert.deepEqual(plain(env.nativeCalls[0].message), {
    action: 'download',
    url: 'https://example.com/files/a.zip',
    mode: 'file',
    referrer: 'https://example.com/page',
    filename: 'a.zip',
  });

  env.send({
    action: 'download',
    url: 'https://example.com/v',
    mode: 'torrent',
    referrer: 'javascript:alert(1)',
    filename: '../evil.zip',
  });
  assert.deepEqual(plain(env.nativeCalls[1].message), {
    action: 'download',
    url: 'https://example.com/v',
  });

  env.send({
    action: 'download',
    url: 'https://example.com/v',
    mode: 'auto',
    referrer: 'https://example.com/v',
    filename: 'folder/evil.zip',
  });
  assert.deepEqual(plain(env.nativeCalls[2].message), {
    action: 'download',
    url: 'https://example.com/v',
    mode: 'auto',
  });
});

test('invalid and non-http URLs never reach the native host', () => {
  const { send, nativeCalls } = loadBackground();
  for (const url of ['', 'file:///etc/passwd', 'javascript:alert(1)', 'not a link', undefined, 42]) {
    const { response } = send({ action: 'download', url });
    assert.equal(response.status, 'error');
    assert.equal(nativeCalls.length, 0);
  }
});

test('missing native host is reported as not_installed with install link', () => {
  const { send } = loadBackground({ lastErrorMessage: 'Specified native messaging host not found.' });
  const { response } = send({ action: 'download', url: 'https://example.com/v' });
  assert.equal(response.status, 'not_installed');
  assert.match(response.installUrl, /github\.com\/DevUs-lab\/PakGrab\/releases/);
});

test('not_running response includes app instructions and install link', () => {
  const { send } = loadBackground({
    nativeHandler: () => ({ status: 'not_running', message: 'PakGrab is not running. Open PakGrab and try again.' }),
  });
  const { response } = send({ action: 'download', url: 'https://example.com/v' });
  assert.equal(response.status, 'not_running');
  assert.match(response.message, /not running/i);
  assert.ok(response.installUrl);
});

test('native host error response is passed through', () => {
  const { send } = loadBackground({ nativeHandler: () => ({ status: 'error', message: 'Please share a valid video link.' }) });
  const { response } = send({ action: 'download', url: 'https://example.com/v' });
  assert.equal(response.status, 'error');
  assert.equal(response.message, 'Please share a valid video link.');
});

test('messages from other senders are rejected', () => {
  const { send, nativeCalls } = loadBackground();
  const { response } = send({ action: 'download', url: 'https://example.com/v' }, { id: 'other-extension' });
  assert.equal(response.status, 'error');
  assert.equal(nativeCalls.length, 0);
});

test('openInstall and ping actions work', () => {
  const { send, tabsCreated } = loadBackground();
  assert.equal(send({ action: 'openInstall' }).response.status, 'ok');
  assert.equal(tabsCreated.length, 1);
  assert.match(tabsCreated[0].url, /releases\/latest$/);
  const ping = send({ action: 'ping' }).response;
  assert.equal(ping.status, 'ok');
  assert.equal(ping.version, '0.1.0');
});

test('captured browser download is sent as a file request and browser copy is cancelled then erased', () => {
  const env = loadBackground();
  env.emitDownloadCreated({
    id: 7,
    url: ' https://example.com/files/report.zip?x=1 ',
    filename: 'C:\\Users\\me\\Downloads\\report.zip',
    referrer: 'https://example.com/page',
  });
  assert.equal(env.nativeCalls.length, 1);
  assert.deepEqual(plain(env.nativeCalls[0].message), {
    action: 'download',
    url: 'https://example.com/files/report.zip?x=1',
    mode: 'file',
    referrer: 'https://example.com/page',
    filename: 'report.zip',
  });
  assert.deepEqual(plain(env.cancelled), [7]);
  assert.equal(env.erased.length, 0);

  env.emitDownloadChanged({ id: 7, state: { current: 'interrupted' } });
  assert.deepEqual(plain(env.erased), [{ id: 7 }]);
  env.emitDownloadChanged({ id: 7, state: { current: 'complete' } });
  assert.equal(env.erased.length, 1);
});

test('captured download extracts unix filename and omits invalid referrer', () => {
  const env = loadBackground();
  env.emitDownloadCreated({
    id: 3,
    url: 'https://example.com/a.bin',
    filename: '/home/me/Downloads/a b.bin',
    referrer: 'javascript:alert(1)',
  });
  assert.equal(env.nativeCalls[0].message.filename, 'a b.bin');
  assert.equal('referrer' in env.nativeCalls[0].message, false);

  env.emitDownloadCreated({
    id: 4,
    url: 'https://example.com/b.bin',
    filename: 'C:\\Downloads\\bad\u0001name.bin',
  });
  assert.equal('filename' in env.nativeCalls[1].message, false);
});

test('capture toggle off leaves browser downloads alone', () => {
  const env = loadBackground({ storage: { captureDownloads: false } });
  env.emitDownloadCreated({ id: 1, url: 'https://example.com/a.zip', filename: 'a.zip' });
  assert.equal(env.nativeCalls.length, 0);
  assert.equal(env.cancelled.length, 0);
  assert.equal(env.erased.length, 0);
});

test('capture ignores non-http downloads, own extension downloads and duplicate ids', () => {
  const env = loadBackground();
  env.emitDownloadCreated({ id: 1, url: 'blob:https://example.com/x' });
  env.emitDownloadCreated({ id: 2, url: 'file:///etc/passwd' });
  env.emitDownloadCreated({ id: 3, url: 'https://example.com/a.zip', byExtensionId: 'test-extension-id' });
  env.emitDownloadCreated(null);
  env.emitDownloadCreated({ url: 'https://example.com/no-id.zip' });
  assert.equal(env.nativeCalls.length, 0);

  env.emitDownloadCreated({ id: 4, url: 'https://example.com/a.zip' });
  env.emitDownloadCreated({ id: 4, url: 'https://example.com/a.zip' });
  assert.equal(env.nativeCalls.length, 1);
  assert.deepEqual(plain(env.cancelled), [4]);
});

test('browser download keeps running when PakGrab is not running, not installed or returns an error', () => {
  const cases = [
    { nativeHandler: () => ({ status: 'not_running', message: 'PakGrab is not running.' }) },
    { nativeHandler: () => ({ status: 'error', message: 'Bad request.' }) },
    { lastErrorMessage: 'Specified native messaging host not found.' },
  ];
  for (const options of cases) {
    const env = loadBackground(options);
    env.emitDownloadCreated({ id: 1, url: 'https://example.com/a.zip', filename: 'a.zip' });
    assert.equal(env.nativeCalls.length, 1);
    assert.equal(env.cancelled.length, 0);
    assert.equal(env.erased.length, 0);
    env.emitDownloadChanged({ id: 1, state: { current: 'complete' } });
    assert.equal(env.erased.length, 0);
  }
});

test('capture erases the browser copy if cancel fails because the download already finished', () => {
  const env = loadBackground({ cancelErrorMessage: 'Cannot cancel a download that has already completed' });
  env.emitDownloadCreated({ id: 5, url: 'https://example.com/a.zip' });
  assert.deepEqual(plain(env.cancelled), [5]);
  assert.deepEqual(plain(env.erased), [{ id: 5 }]);
});
