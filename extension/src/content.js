// PakGrab — Content script.
// Injects a small "Download" button over visible <video> elements using an
// isolated Shadow DOM overlay. No external requests are made here, so it
// works with Brave Shields on or off.
(() => {
  'use strict';

  if (window.__pakgrabContentLoaded) return;
  window.__pakgrabContentLoaded = true;

  const INSTALL_URL = 'https://github.com/DevUs-lab/PakGrab/releases/latest';
  const MIN_WIDTH = 200;
  const MIN_HEIGHT = 120;
  const SCAN_INTERVAL_MS = 2000;
  const BUTTON_FEEDBACK_MS = 3000;

  /** @type {Map<HTMLVideoElement, {button: HTMLButtonElement, visible: boolean, timer: number | undefined}>} */
  const entries = new Map();
  let host = null;
  let shadow = null;
  let buttonLayer = null;
  let banner = null;
  let bannerTimer = undefined;
  let scanTimer = undefined;
  let positionFrame = 0;
  let listenersAttached = false;
  let resizeObserver = null;

  function fullscreenElement() {
    return (
      document.fullscreenElement ||
      document.webkitFullscreenElement ||
      document.mozFullScreenElement ||
      null
    );
  }

  const STYLE_TEXT = `
    :host { all: initial; }
    .pakgrab-layer { position: fixed; inset: 0; pointer-events: none; overflow: hidden; }
    .pakgrab-btn {
      position: fixed; left: 0; top: 0; display: none;
      pointer-events: auto; cursor: pointer; z-index: 1;
      padding: 7px 11px; border: none; border-radius: 7px;
      background: #1A7A4A; color: #ffffff;
      font: 600 13px/1.1 system-ui, -apple-system, "Segoe UI", Roboto, Arial, sans-serif;
      box-shadow: 0 2px 8px rgba(0, 0, 0, 0.35);
      white-space: nowrap; letter-spacing: 0.1px;
      transition: background-color 120ms ease, opacity 120ms ease;
    }
    .pakgrab-btn:hover { background: #145C38; }
    .pakgrab-btn:active { background: #0F462B; }
    .pakgrab-btn:disabled { opacity: 0.75; cursor: default; }
    .pakgrab-btn:focus-visible { outline: 2px solid #ffffff; outline-offset: 2px; }
    .pakgrab-banner {
      position: fixed; top: 16px; right: 16px; z-index: 2;
      pointer-events: auto; display: none; align-items: center; gap: 10px;
      max-width: 320px; padding: 10px 12px; border-radius: 9px;
      background: #ffffff; color: #18201C;
      font: 500 13px/1.35 system-ui, -apple-system, "Segoe UI", Roboto, Arial, sans-serif;
      box-shadow: 0 6px 22px rgba(0, 0, 0, 0.28);
      border: 1px solid #D7DFD9;
    }
    .pakgrab-banner.pakgrab-show { display: flex; }
    .pakgrab-banner-text { flex: 1; }
    .pakgrab-banner a {
      color: #1A7A4A; font-weight: 700; text-decoration: underline;
      white-space: nowrap; cursor: pointer;
    }
    .pakgrab-banner-close {
      border: none; background: transparent; color: #5B6A60;
      font-size: 18px; line-height: 1; cursor: pointer; padding: 0 2px;
    }
  `;

  function overlayParent() {
    const fullscreen = fullscreenElement();
    if (fullscreen && fullscreen.tagName !== 'VIDEO') return fullscreen;
    return document.documentElement;
  }

  function attachHost() {
    if (!host) return;
    const parent = overlayParent();
    if (host.parentNode !== parent) {
      try {
        parent.appendChild(host);
      } catch (_error) {
        document.documentElement.appendChild(host);
      }
    }
  }

  function ensureHost() {
    if (host && host.isConnected) {
      attachHost();
      return;
    }
    host = document.createElement('div');
    host.id = 'pakgrab-overlay-host';
    host.setAttribute('data-pakgrab', 'overlay');
    host.style.cssText = 'all: initial; position: fixed; inset: 0; pointer-events: none; z-index: 2147483647;';
    shadow = host.attachShadow({ mode: 'open' });

    const style = document.createElement('style');
    style.textContent = STYLE_TEXT;
    buttonLayer = document.createElement('div');
    buttonLayer.className = 'pakgrab-layer';

    banner = document.createElement('div');
    banner.className = 'pakgrab-banner';
    banner.setAttribute('role', 'status');

    shadow.append(style, buttonLayer, banner);
    attachHost();

    if (!listenersAttached) {
      listenersAttached = true;
      window.addEventListener('scroll', schedulePositionUpdate, { capture: true, passive: true });
      window.addEventListener('resize', schedulePositionUpdate, { passive: true });
      window.addEventListener('popstate', scheduleScan);
      window.addEventListener('hashchange', scheduleScan);
      if (typeof ResizeObserver !== 'undefined') {
        resizeObserver = new ResizeObserver(schedulePositionUpdate);
      }
      const onFullscreenChange = () => {
        attachHost();
        schedulePositionUpdate();
      };
      document.addEventListener('fullscreenchange', onFullscreenChange);
      document.addEventListener('webkitfullscreenchange', onFullscreenChange);
      document.addEventListener('mozfullscreenchange', onFullscreenChange);
    }
  }

  function showBanner(message, installUrl) {
    if (!banner) return;
    banner.textContent = '';

    const text = document.createElement('span');
    text.className = 'pakgrab-banner-text';
    text.textContent = message;
    banner.appendChild(text);

    if (installUrl) {
      const link = document.createElement('a');
      link.href = installUrl;
      link.target = '_blank';
      link.rel = 'noopener noreferrer';
      link.textContent = 'Install PakGrab';
      banner.appendChild(link);
    }

    const close = document.createElement('button');
    close.type = 'button';
    close.className = 'pakgrab-banner-close';
    close.setAttribute('aria-label', 'Dismiss');
    close.textContent = '\u00D7';
    close.addEventListener('click', hideBanner);
    banner.appendChild(close);

    banner.classList.add('pakgrab-show');
    if (bannerTimer) clearTimeout(bannerTimer);
    bannerTimer = setTimeout(hideBanner, 9000);
  }

  function hideBanner() {
    if (!banner) return;
    banner.classList.remove('pakgrab-show');
    if (bannerTimer) {
      clearTimeout(bannerTimer);
      bannerTimer = undefined;
    }
  }

  function resetButton(entry) {
    if (entry.timer) clearTimeout(entry.timer);
    entry.timer = setTimeout(() => {
      entry.button.disabled = false;
      entry.button.textContent = 'Download';
      entry.button.title = 'Download this page with PakGrab';
      entry.timer = undefined;
    }, BUTTON_FEEDBACK_MS);
  }

  function requestDownload(entry) {
    const button = entry.button;
    if (button.disabled) return;
    button.disabled = true;
    button.textContent = 'Sending\u2026';

    const pageUrl = typeof pakgrabResolvePageUrl === 'function'
      ? pakgrabResolvePageUrl(window, document)
      : location.href;

    try {
      if (typeof chrome === 'undefined' || !chrome.runtime || !chrome.runtime.sendMessage) {
        throw new Error('Extension context unavailable');
      }
      chrome.runtime.sendMessage({ action: 'download', url: pageUrl }, (response) => {
        const lastError = chrome.runtime && chrome.runtime.lastError;
        if (lastError || !response) {
          button.textContent = 'Get PakGrab';
          showBanner(
            'PakGrab desktop app was not found. Install PakGrab and run the native host installer.',
            INSTALL_URL,
          );
          resetButton(entry);
          return;
        }
        if (response.status === 'ok') {
          button.textContent = 'Sent \u2713';
          button.title = 'Sent to PakGrab';
          resetButton(entry);
          return;
        }
        if (response.status === 'not_running') {
          button.textContent = 'Open PakGrab';
          showBanner('Open the PakGrab desktop app, then try again.', null);
          resetButton(entry);
          return;
        }
        if (response.status === 'not_installed') {
          button.textContent = 'Get PakGrab';
          showBanner(
            response.message || 'PakGrab desktop app was not found. Install it and run the native host installer.',
            response.installUrl || INSTALL_URL,
          );
          resetButton(entry);
          return;
        }
        button.textContent = 'Try again';
        showBanner(
          response.message || 'Could not send this link to PakGrab.',
          response.installUrl || null,
        );
        resetButton(entry);
      });
    } catch (_error) {
      // Extension was reloaded or context invalidated.
      button.textContent = 'Download';
      button.disabled = false;
      showBanner('Reload this page and try again. If the problem continues, reload the PakGrab extension.', null);
    }
  }

  function createEntry(video) {
    const button = document.createElement('button');
    button.type = 'button';
    button.className = 'pakgrab-btn';
    button.textContent = 'Download';
    button.title = 'Download this page with PakGrab';
    button.setAttribute('aria-label', 'Download this video with PakGrab');

    const entry = { button, visible: false, timer: undefined };
    button.addEventListener('click', (event) => {
      event.preventDefault();
      event.stopPropagation();
      requestDownload(entry);
    });
    button.addEventListener('mousedown', (event) => event.stopPropagation());
    button.addEventListener('pointerdown', (event) => event.stopPropagation());
    buttonLayer.appendChild(button);
    entries.set(video, entry);
    if (resizeObserver && typeof resizeObserver.observe === 'function') {
      try {
        resizeObserver.observe(video);
      } catch (_error) {
        // Ignore videos that cannot be observed.
      }
    }
    return entry;
  }

  function updatePositions() {
    positionFrame = 0;
    if (!host) return;
    const viewportWidth = window.innerWidth;
    const viewportHeight = window.innerHeight;

    for (const [video, entry] of entries) {
      if (!video.isConnected) continue;
      const rect = video.getBoundingClientRect();
      const visible =
        rect.width >= MIN_WIDTH &&
        rect.height >= MIN_HEIGHT &&
        rect.bottom > 0 &&
        rect.right > 0 &&
        rect.top < viewportHeight &&
        rect.left < viewportWidth;

      if (!visible) {
        if (entry.visible) {
          entry.button.style.display = 'none';
          entry.visible = false;
        }
        continue;
      }

      const buttonWidth = entry.button.offsetWidth || 96;
      const buttonHeight = entry.button.offsetHeight || 30;
      const visibleLeft = Math.max(rect.left, 0);
      const visibleRight = Math.min(rect.right, viewportWidth);
      const visibleTop = Math.max(rect.top, 0);
      const visibleBottom = Math.min(rect.bottom, viewportHeight);

      let left = visibleRight - buttonWidth - 8;
      left = Math.max(visibleLeft + 8, left);
      let top = visibleTop + 8;
      top = Math.min(top, visibleBottom - buttonHeight - 8);
      top = Math.max(8, top);
      left = Math.max(8, Math.min(left, viewportWidth - buttonWidth - 8));

      entry.button.style.display = 'block';
      entry.button.style.transform = `translate(${Math.round(left)}px, ${Math.round(top)}px)`;
      entry.visible = true;
    }
  }

  function schedulePositionUpdate() {
    if (positionFrame) return;
    positionFrame = requestAnimationFrame(updatePositions);
  }

  function scanVideos() {
    if (document.hidden) return;
    ensureHost();

    const videos = document.querySelectorAll('video');
    const seen = new Set(videos);
    let added = false;
    for (const video of videos) {
      if (!entries.has(video)) {
        createEntry(video);
        added = true;
      }
    }
    for (const [video, entry] of entries) {
      if (!seen.has(video)) {
        if (entry.timer) clearTimeout(entry.timer);
        if (resizeObserver && typeof resizeObserver.unobserve === 'function') {
          try {
            resizeObserver.unobserve(video);
          } catch (_error) {
            // Ignore videos that were already released.
          }
        }
        entry.button.remove();
        entries.delete(video);
      }
    }
    if (added) schedulePositionUpdate();
    schedulePositionUpdate();
  }

  function scheduleScan() {
    if (scanTimer) return;
    scanTimer = setTimeout(() => {
      scanTimer = undefined;
      scanVideos();
    }, 300);
  }

  ensureHost();
  scanVideos();

  const observer = new MutationObserver(scheduleScan);
  observer.observe(document.documentElement, { childList: true, subtree: true });
  setInterval(scanVideos, SCAN_INTERVAL_MS);
  document.addEventListener('visibilitychange', () => {
    if (!document.hidden) scanVideos();
  });
})();
