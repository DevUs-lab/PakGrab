// PakGrab — Background Service Worker (Phase 4: Native Messaging bridge)
// TODO(Phase 4): Connect to native host com.umairdevus.pakgrab
// and relay download requests from the content script / popup.

chrome.runtime.onMessage.addListener((message, sender, sendResponse) => {
  // TODO(Phase 4): Forward URL to native messaging host
  console.log('[PakGrab] background received:', message);
  sendResponse({ status: 'ok' });
});
