// PakGrab — page URL resolution for the overlay button.
// Kept in its own file so it can be unit-tested in Node without a DOM.
//
// - Top-level page: use its own location.
// - Same-origin iframe: use the top-level page URL.
// - Cross-origin iframe: the top URL is unreadable, so use the embedding
//   page from document.referrer when it is an http(s) URL; otherwise fall
//   back to the frame's own URL.
function pakgrabResolvePageUrl(win, doc) {
  const ownHref = win && win.location && typeof win.location.href === 'string' ? win.location.href : '';
  let isTop = true;
  try {
    isTop = !win || !win.top || win.top === win;
  } catch (_error) {
    isTop = false;
  }
  if (!isTop) {
    try {
      const topHref = win.top.location.href;
      if (typeof topHref === 'string' && /^https?:\/\//i.test(topHref)) return topHref;
    } catch (_error) {
      // Cross-origin frame: reading the top location is blocked by the browser.
    }
    if (doc && typeof doc.referrer === 'string' && /^https?:\/\//i.test(doc.referrer)) {
      return doc.referrer;
    }
  }
  return ownHref;
}

if (typeof globalThis !== 'undefined') {
  globalThis.pakgrabResolvePageUrl = pakgrabResolvePageUrl;
}
