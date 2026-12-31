// PakGrab — Background service worker / event page.
// Relays validated download requests to the PakGrab desktop app through the
// Native Messaging host (com.umairdevus.pakgrab -> "PakGrab --native-host").
'use strict';

const NATIVE_HOST = 'com.umairdevus.pakgrab';
const INSTALL_URL = 'https://github.com/DevUs-lab/PakGrab/releases/latest';
const CAPTURE_KEY = 'captureDownloads';

function isHttpUrl(raw) {
  if (typeof raw !== 'string') return false;
  try {
    const parsed = new URL(raw.trim());
    return (parsed.protocol === 'http:' || parsed.protocol === 'https:') && Boolean(parsed.hostname);
  } catch (_error) {
    return false;
  }
}

function cleanFilename(raw) {
  if (typeof raw !== 'string') return '';
  const trimmed = raw.trim();
  if (!trimmed || trimmed === '.' || trimmed === '..') return '';
  if (/[\\/\u0000-\u001f\u007f]/.test(trimmed)) return '';
  return trimmed;
}

function baseFilename(raw) {
  if (typeof raw !== 'string') return '';
  return cleanFilename(raw.split(/[\\/]/).pop());
}

function sendToNative(payload, sendResponse) {
  const trimmed = typeof payload.url === 'string' ? payload.url.trim() : '';
  if (!isHttpUrl(trimmed)) {
    sendResponse({ status: 'error', message: 'This page link cannot be downloaded. Only http and https links are supported.' });
    return;
  }
  const message = { action: 'download', url: trimmed };
  if (payload.mode === 'file' || payload.mode === 'video' || payload.mode === 'auto') {
    message.mode = payload.mode;
  }
  const referrer = typeof payload.referrer === 'string' ? payload.referrer.trim() : '';
  if (isHttpUrl(referrer) && referrer !== trimmed) message.referrer = referrer;
  const filename = cleanFilename(payload.filename);
  if (filename) message.filename = filename;

  try {
    chrome.runtime.sendNativeMessage(NATIVE_HOST, message, (response) => {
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
      const responseMessage = typeof response.message === 'string' ? response.message : '';
      if (status === 'ok') {
        sendResponse({ status: 'ok', message: responseMessage || 'Sent to PakGrab.' });
      } else if (status === 'not_running') {
        sendResponse({
          status: 'not_running',
          message: responseMessage || 'Open the PakGrab desktop app first, then try again.',
          installUrl: INSTALL_URL,
        });
      } else {
        sendResponse({ status: 'error', message: responseMessage || 'Could not send the link to PakGrab.' });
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

function sendDownload(message, sendResponse) {
  const payload = typeof message === 'string' ? { url: message } : message;
  sendToNative(payload, sendResponse);
}

// --- Context menus --------------------------------------------------------

const MENU_LINK = 'pakgrab-download-link';
const MENU_MEDIA = 'pakgrab-download-media';
const MENU_PAGE = 'pakgrab-download-page';
const CONTEXT_MENUS = [
  { id: MENU_LINK, title: 'Download link with PakGrab', contexts: ['link'] },
  { id: MENU_MEDIA, title: 'Download media with PakGrab', contexts: ['video', 'audio'] },
  { id: MENU_PAGE, title: 'Download this page with PakGrab', contexts: ['page', 'frame'] },
];

function registerContextMenus() {
  if (!chrome.contextMenus || !chrome.contextMenus.create) return;
  const createAll = () => {
    for (const item of CONTEXT_MENUS) {
      try {
        chrome.contextMenus.create(item, () => {
          void chrome.runtime.lastError;
        });
      } catch (_error) {
        // The menu may already exist; nothing else to do.
      }
    }
  };
  if (chrome.contextMenus.removeAll) {
    try {
      chrome.contextMenus.removeAll(() => {
        void chrome.runtime.lastError;
        createAll();
      });
    } catch (_error) {
      createAll();
    }
  } else {
    createAll();
  }
}

function handleContextMenuClick(info, tab) {
  if (!info || typeof info.menuItemId !== 'string') return;
  const pageUrl = (typeof info.pageUrl === 'string' && info.pageUrl)
    || (tab && typeof tab.url === 'string' ? tab.url : '');
  let url = '';
  let mode = 'auto';
  if (info.menuItemId === MENU_LINK) {
    url = info.linkUrl;
    mode = 'auto';
  } else if (info.menuItemId === MENU_MEDIA) {
    url = info.srcUrl || info.videoUrl || info.audioUrl;
    mode = 'auto';
  } else if (info.menuItemId === MENU_PAGE) {
    url = pageUrl;
    mode = 'video';
  } else {
    return;
  }
  url = typeof url === 'string' ? url.trim() : '';
  if (!isHttpUrl(url)) return;

  const payload = { url, mode };
  const referrer = typeof pageUrl === 'string' ? pageUrl.trim() : '';
  if (isHttpUrl(referrer) && referrer !== url) payload.referrer = referrer;
  sendToNative(payload, () => {});
}

if (chrome.contextMenus && chrome.contextMenus.onClicked && chrome.contextMenus.onClicked.addListener) {
  chrome.contextMenus.onClicked.addListener(handleContextMenuClick);
}
if (chrome.runtime.onInstalled && chrome.runtime.onInstalled.addListener) {
  chrome.runtime.onInstalled.addListener(() => registerContextMenus());
}
if (chrome.runtime.onStartup && chrome.runtime.onStartup.addListener) {
  chrome.runtime.onStartup.addListener(() => registerContextMenus());
}

// --- Browser download capture ---------------------------------------------

const processedDownloads = new Set();
const eraseWhenDone = new Set();

function readCaptureSetting(callback) {
  if (!chrome.storage || !chrome.storage.local || !chrome.storage.local.get) {
    callback(true);
    return;
  }
  try {
    chrome.storage.local.get({ [CAPTURE_KEY]: true }, (items) => {
      if (chrome.runtime.lastError || !items) {
        callback(true);
        return;
      }
      callback(items[CAPTURE_KEY] !== false);
    });
  } catch (_error) {
    callback(true);
  }
}

function eraseDownload(id) {
  if (!chrome.downloads || !chrome.downloads.erase) return;
  try {
    chrome.downloads.erase({ id }, () => {
      void chrome.runtime.lastError;
    });
  } catch (_error) {
    // Ignore: the browser may already have removed the entry.
  }
}

function handleChangedDownload(delta) {
  if (!delta || delta.id === undefined || delta.id === null) return;
  if (!eraseWhenDone.has(delta.id)) return;
  const state = delta.state && delta.state.current;
  if (state !== 'complete' && state !== 'interrupted') return;
  eraseWhenDone.delete(delta.id);
  eraseDownload(delta.id);
}

function handleCreatedDownload(item) {
  if (!item || item.id === undefined || item.id === null) return;
  if (!isHttpUrl(item.url)) return;
  if (item.byExtensionId && item.byExtensionId === chrome.runtime.id) return;
  if (processedDownloads.has(item.id)) return;
  processedDownloads.add(item.id);

  readCaptureSetting((enabled) => {
    if (!enabled) return;
    if (eraseWhenDone.has(item.id)) return;
    const payload = { url: item.url, mode: 'file' };
    const referrer = typeof item.referrer === 'string' ? item.referrer.trim() : '';
    if (isHttpUrl(referrer) && referrer !== item.url.trim()) payload.referrer = referrer;
    const filename = baseFilename(item.filename);
    if (filename) payload.filename = filename;

    sendToNative(payload, (response) => {
      // Leave the browser download running unless PakGrab accepted it.
      if (!response || response.status !== 'ok') return;
      if (eraseWhenDone.has(item.id)) return;
      eraseWhenDone.add(item.id);
      if (!chrome.downloads || !chrome.downloads.cancel) return;
      try {
        chrome.downloads.cancel(item.id, () => {
          const lastError = chrome.runtime.lastError;
          if (lastError) {
            // Already finished before cancel took effect: remove the browser copy.
            if (eraseWhenDone.has(item.id)) {
              eraseWhenDone.delete(item.id);
              eraseDownload(item.id);
            }
          }
        });
      } catch (_error) {
        eraseWhenDone.delete(item.id);
      }
    });
  });
}

if (chrome.downloads && chrome.downloads.onCreated && chrome.downloads.onCreated.addListener) {
  chrome.downloads.onCreated.addListener(handleCreatedDownload);
  if (chrome.downloads.onChanged && chrome.downloads.onChanged.addListener) {
    chrome.downloads.onChanged.addListener(handleChangedDownload);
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
    sendDownload(message, sendResponse);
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
