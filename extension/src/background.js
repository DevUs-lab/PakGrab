// PakGrab — Background service worker / event page.
// Relays validated download requests to the PakGrab desktop app through the
// Native Messaging host (com.umairdevus.pakgrab -> "PakGrab --native-host").
'use strict';

const NATIVE_HOST = 'com.umairdevus.pakgrab';
const INSTALL_URL = 'https://github.com/DevUs-lab/PakGrab/releases/latest';

function isHttpUrl(raw) {
  if (typeof raw !== 'string') return false;
  try {
    const parsed = new URL(raw.trim());
    return (parsed.protocol === 'http:' || parsed.protocol === 'https:') && Boolean(parsed.hostname);
  } catch (_error) {
    return false;
  }
}

function sendDownload(url, sendResponse) {
  const trimmed = typeof url === 'string' ? url.trim() : '';
  if (!isHttpUrl(trimmed)) {
    sendResponse({ status: 'error', message: 'This page link cannot be downloaded. Only http and https links are supported.' });
    return;
  }
  try {
    chrome.runtime.sendNativeMessage(NATIVE_HOST, { action: 'download', url: trimmed }, (response) => {
      const lastError = chrome.runtime.lastError;
      if (lastError || !response) {
        sendResponse({
          status: 'not_installed',
          message: 'PakGrab desktop app was not found. Install it and run the native host installer.',
          installUrl: INSTALL_URL,
        });
        return;
      }
      const status = typeof response.status === 'string' ? response.status : 'error';
      const message = typeof response.message === 'string' ? response.message : '';
      if (status === 'ok') {
        sendResponse({ status: 'ok', message: message || 'Sent to PakGrab.' });
      } else if (status === 'not_running') {
        sendResponse({
          status: 'not_running',
          message: message || 'Open the PakGrab desktop app first, then try again.',
          installUrl: INSTALL_URL,
        });
      } else {
        sendResponse({ status: 'error', message: message || 'Could not send the link to PakGrab.' });
      }
    });
  } catch (_error) {
    sendResponse({
      status: 'not_installed',
      message: 'PakGrab desktop app was not found. Install it and run the native host installer.',
      installUrl: INSTALL_URL,
    });
  }
}

chrome.runtime.onMessage.addListener((message, sender, sendResponse) => {
  if (!message || typeof message !== 'object') return false;

  if (message.action === 'download') {
    // Only accept messages from this extension's own pages/scripts.
    if (!sender || sender.id !== chrome.runtime.id) {
      sendResponse({ status: 'error', message: 'Unauthorized request.' });
      return false;
    }
    sendDownload(message.url, sendResponse);
    return true;
  }

  if (message.action === 'openInstall') {
    chrome.tabs.create({ url: INSTALL_URL });
    sendResponse({ status: 'ok' });
    return false;
  }

  if (message.action === 'ping') {
    sendResponse({ status: 'ok', version: chrome.runtime.getManifest().version });
    return false;
  }

  return false;
});
