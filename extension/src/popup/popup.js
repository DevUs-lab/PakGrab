// PakGrab Popup
'use strict';

(() => {
  const INSTALL_URL = 'https://github.com/DevUs-lab/PakGrab/releases/latest';
  const downloadBtn = document.getElementById('downloadBtn');
  const statusEl = document.getElementById('status');
  const pageEl = document.getElementById('page');
  const installBox = document.getElementById('installBox');
  const installLink = document.getElementById('installLink');
  const installMessage = document.getElementById('installMessage');
  const captureToggle = document.getElementById('captureToggle');

  installLink.href = INSTALL_URL;

  let activeTabUrl = '';

  function loadCaptureSetting() {
    if (typeof chrome === 'undefined' || !chrome.storage || !chrome.storage.local) return;
    chrome.storage.local.get({ captureDownloads: true }, (items) => {
      if (chrome.runtime.lastError) return;
      captureToggle.checked = !items || items.captureDownloads !== false;
    });
  }

  loadCaptureSetting();

  captureToggle.addEventListener('change', () => {
    const enabled = Boolean(captureToggle.checked);
    if (typeof chrome !== 'undefined' && chrome.storage && chrome.storage.local) {
      chrome.storage.local.set({ captureDownloads: enabled }, () => {
        void chrome.runtime.lastError;
      });
    }
    hideInstall();
    setStatus(
      enabled
        ? 'Browser downloads will be sent to PakGrab when it is running.'
        : 'Browser downloads will stay in the browser.',
      '',
    );
  });

  function setStatus(message, kind) {
    statusEl.textContent = message || '';
    statusEl.className = kind || '';
  }

  function showInstall(message) {
    installMessage.textContent = message;
    installBox.classList.add('show');
  }

  function hideInstall() {
    installBox.classList.remove('show');
  }

  function isHttpUrl(raw) {
    try {
      const parsed = new URL(raw);
      return parsed.protocol === 'http:' || parsed.protocol === 'https:';
    } catch (_error) {
      return false;
    }
  }

  if (typeof chrome !== 'undefined' && chrome.tabs && chrome.tabs.query) {
    chrome.tabs.query({ active: true, currentWindow: true }, (tabs) => {
      const tab = tabs && tabs[0];
      activeTabUrl = tab && typeof tab.url === 'string' ? tab.url : '';
      pageEl.textContent = activeTabUrl || 'No page detected';
      if (!isHttpUrl(activeTabUrl)) {
        downloadBtn.disabled = true;
        setStatus('Open a normal web page (http or https) to use PakGrab.', 'error');
      }
    });
  }

  downloadBtn.addEventListener('click', () => {
    hideInstall();
    if (!isHttpUrl(activeTabUrl)) {
      setStatus('This page cannot be downloaded.', 'error');
      return;
    }
    downloadBtn.disabled = true;
    setStatus('Sending to PakGrab…', '');

    chrome.runtime.sendMessage({ action: 'download', url: activeTabUrl }, (response) => {
      downloadBtn.disabled = false;
      const lastError = chrome.runtime.lastError;
      if (lastError || !response) {
        setStatus('Could not reach the extension background worker.', 'error');
        showInstall('Reload the extension and try again. If PakGrab is not installed, download it below.');
        return;
      }
      if (response.status === 'ok') {
        setStatus(response.message || 'Sent to PakGrab!', 'ok');
        return;
      }
      if (response.status === 'not_running') {
        setStatus(response.message || 'PakGrab is not running. Open the desktop app and try again.', 'error');
        showInstall('The desktop app must be open to receive links.');
        return;
      }
      if (response.status === 'not_installed') {
        setStatus('PakGrab desktop app was not found.', 'error');
        showInstall('Install PakGrab for Windows or Linux, then run the native host installer script.');
        return;
      }
      setStatus(response.message || 'Could not send this link to PakGrab.', 'error');
    });
  });
})();
