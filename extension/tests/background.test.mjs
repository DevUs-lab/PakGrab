import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import vm from 'node:vm';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const source = readFileSync(join(root, 'src', 'background.js'), 'utf8');

function loadBackground({ nativeHandler, lastErrorMessage = null } = {}) {
  const listeners = [];
  const nativeCalls = [];
  const tabsCreated = [];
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
  return { send, nativeCalls, tabsCreated };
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
