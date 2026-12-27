// PakGrab Popup
document.getElementById('downloadBtn').addEventListener('click', () => {
  chrome.tabs.query({ active: true, currentWindow: true }, (tabs) => {
    const url = tabs[0]?.url;
    if (!url) {
      document.getElementById('status').textContent = 'Could not detect page URL.';
      return;
    }
    // TODO(Phase 4): Send URL to background script -> native messaging host
    chrome.runtime.sendMessage({ action: 'download', url }, (response) => {
      document.getElementById('status').textContent =
        response?.status === 'ok' ? 'Sent to PakGrab!' : 'App not running — please open PakGrab first.';
    });
  });
});
