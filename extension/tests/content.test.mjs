import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import vm from 'node:vm';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const urlSource = readFileSync(join(root, 'src', 'content_url.js'), 'utf8');
const contentSource = readFileSync(join(root, 'src', 'content.js'), 'utf8');

function loadUrlResolver() {
  const sandbox = { globalThis: null };
  sandbox.globalThis = sandbox;
  vm.runInNewContext(urlSource, sandbox);
  return sandbox.pakgrabResolvePageUrl;
}

test('page URL resolver keeps top-level page URL', () => {
  const resolveUrl = loadUrlResolver();
  const win = { location: { href: 'https://example.com/watch?v=1' }, top: null };
  win.top = win;
  assert.equal(resolveUrl(win, { referrer: '' }), 'https://example.com/watch?v=1');
});

test('page URL resolver uses same-origin top URL from an iframe', () => {
  const resolveUrl = loadUrlResolver();
  const top = { location: { href: 'https://example.com/page' } };
  const win = { location: { href: 'https://example.com/embed/1' }, top };
  top.top = top;
  assert.equal(resolveUrl(win, { referrer: 'https://example.com/page' }), 'https://example.com/page');
});

test('page URL resolver falls back to the embedding page for cross-origin iframes', () => {
  const resolveUrl = loadUrlResolver();
  const top = {};
  Object.defineProperty(top, 'location', {
    get() {
      throw new Error('SecurityError');
    },
  });
  const win = { location: { href: 'https://player.example/embed/1' }, top };
  assert.equal(resolveUrl(win, { referrer: 'https://news.example/article' }), 'https://news.example/article');
  assert.equal(resolveUrl(win, { referrer: 'not a url' }), 'https://player.example/embed/1');
});

function createFakeDom({ href = 'https://example.com/watch?v=1', referrer = '' } = {}) {
  class ClassList {
    constructor() {
      this.values = new Set();
    }
    add(name) {
      this.values.add(name);
    }
    remove(name) {
      this.values.delete(name);
    }
    contains(name) {
      return this.values.has(name);
    }
  }

  class Element {
    constructor(tagName) {
      this.tagName = tagName.toUpperCase();
      this.children = [];
      this.parentNode = null;
      this.listeners = new Map();
      this.style = { cssText: '', display: '', transform: '' };
      this.classList = new ClassList();
      this.attributes = {};
      this.href = '';
      this.offsetWidth = 96;
      this.offsetHeight = 30;
      this.isConnected = false;
      this.textContent = '';
      this.disabled = false;
    }
    setAttribute(name, value) {
      this.attributes[name] = value;
    }
    addEventListener(type, fn) {
      if (!this.listeners.has(type)) this.listeners.set(type, []);
      this.listeners.get(type).push(fn);
    }
    dispatch(type, event) {
      for (const fn of this.listeners.get(type) || []) fn(event);
    }
    appendChild(child) {
      child.parentNode = this;
      child.isConnected = true;
      this.children.push(child);
      return child;
    }
    append(...nodes) {
      for (const node of nodes) this.appendChild(node);
    }
    remove() {
      if (this.parentNode) {
        this.parentNode.children = this.parentNode.children.filter((child) => child !== this);
        this.parentNode = null;
      }
      this.isConnected = false;
    }
    attachShadow() {
      const shadow = new Element('shadow-root');
      this.shadowRoot = shadow;
      return shadow;
    }
  }

  const allElements = [];
  const createElement = (tag) => {
    const element = new Element(tag);
    allElements.push(element);
    return element;
  };
  const videos = [];
  const makeVideo = () => {
    const video = new Element('video');
    video.isConnected = true;
    video.getBoundingClientRect = () => ({ left: 40, top: 60, right: 680, bottom: 420, width: 640, height: 360 });
    videos.push(video);
    return video;
  };

  const rootElement = createElement('div');
  rootElement.isConnected = true;

  const document = {
    documentElement: rootElement,
    hidden: false,
    referrer,
    fullscreenElement: null,
    listeners: new Map(),
    createElement,
    querySelectorAll(selector) {
      return selector === 'video' ? videos.filter((video) => video.isConnected) : [];
    },
    addEventListener(type, fn) {
      if (!this.listeners.has(type)) this.listeners.set(type, []);
      this.listeners.get(type).push(fn);
    },
  };

  const windowListeners = new Map();
  const pendingFrames = [];
  let frameId = 0;
  let intervalFn = null;
  const timers = [];
  const sandbox = {
    document,
    location: { href },
    innerWidth: 1280,
    innerHeight: 720,
    addEventListener(type, fn) {
      if (!windowListeners.has(type)) windowListeners.set(type, []);
      windowListeners.get(type).push(fn);
    },
  };
  sandbox.window = sandbox;
  sandbox.top = sandbox;
  sandbox.globalThis = sandbox;
  sandbox.requestAnimationFrame = (fn) => {
    pendingFrames.push(fn);
    frameId += 1;
    return frameId;
  };
  sandbox.cancelAnimationFrame = () => {};
  sandbox.setTimeout = (fn, delay) => {
    timers.push({ fn, delay });
    return timers.length;
  };
  sandbox.clearTimeout = () => {};
  sandbox.setInterval = (fn) => {
    intervalFn = fn;
    return 1;
  };
  sandbox.clearInterval = () => {};
  sandbox.MutationObserver = class {
    observe() {}
    disconnect() {}
  };

  const messages = [];
  let respond = () => ({ status: 'ok', message: 'Sent to PakGrab.' });
  sandbox.chrome = {
    runtime: {
      lastError: null,
      sendMessage(message, callback) {
        messages.push(message);
        callback(respond(message));
      },
    },
  };

  const flushFrames = () => {
    while (pendingFrames.length) {
      const fn = pendingFrames.shift();
      fn();
    }
  };
  const scan = () => {
    if (intervalFn) intervalFn();
    flushFrames();
  };

  vm.runInNewContext(urlSource, sandbox);
  vm.runInNewContext(contentSource, sandbox);

  return {
    sandbox,
    document,
    videos,
    messages,
    makeVideo,
    flushFrames,
    scan,
    setRespond(fn) {
      respond = fn;
    },
    overlays() {
      return allElements.filter((el) => el.id === 'pakgrab-overlay-host');
    },
  };
}

function overlayButton(fake) {
  const host = fake.overlays()[0];
  assert.ok(host, 'overlay host should exist');
  const layer = host.shadowRoot.children.find((child) => child.className === 'pakgrab-layer');
  return { host, layer };
}

test('content script injects one overlay and one button per visible video', () => {
  const fake = createFakeDom();
  assert.equal(fake.overlays().length, 1);
  assert.equal(overlayButton(fake).layer.children.length, 0);

  fake.makeVideo();
  fake.makeVideo();
  fake.scan();
  const { layer } = overlayButton(fake);
  assert.equal(layer.children.length, 2);
  for (const button of layer.children) {
    assert.equal(button.textContent, 'Download');
    assert.equal(button.style.display, 'block');
    assert.match(button.style.transform, /^translate\(/);
  }

  // Running the script a second time must not add another overlay/buttons.
  vm.runInNewContext(contentSource, fake.sandbox);
  fake.scan();
  assert.equal(fake.overlays().length, 1);
  assert.equal(overlayButton(fake).layer.children.length, 2);

  // Removing a video removes its button; SPA re-renders do not duplicate.
  fake.videos[0].isConnected = false;
  fake.scan();
  assert.equal(overlayButton(fake).layer.children.length, 1);
});

test('clicking Download sends the page URL and reports success', () => {
  const fake = createFakeDom({ href: 'https://example.com/watch?v=42&list=abc' });
  fake.makeVideo();
  fake.scan();
  const button = overlayButton(fake).layer.children[0];

  button.dispatch('click', { preventDefault() {}, stopPropagation() {} });
  assert.deepEqual(
    fake.messages.map((m) => ({ action: m.action, url: m.url })),
    [{ action: 'download', url: 'https://example.com/watch?v=42&list=abc' }],
  );
  assert.equal(button.textContent, 'Sent \u2713');
  assert.equal(button.disabled, true);

  const banner = fake.overlays()[0].shadowRoot.children.find((child) => child.className === 'pakgrab-banner');
  assert.equal(banner.classList.contains('pakgrab-show'), false);
});

test('clicking Download from a cross-origin iframe sends the embedding page URL', () => {
  const fake = createFakeDom({ href: 'https://player.example/embed/7', referrer: 'https://news.example/story' });
  const top = {};
  Object.defineProperty(top, 'location', {
    get() {
      throw new Error('SecurityError');
    },
  });
  fake.sandbox.top = top;
  fake.makeVideo();
  fake.scan();
  const button = overlayButton(fake).layer.children[0];
  button.dispatch('click', { preventDefault() {}, stopPropagation() {} });
  assert.equal(fake.messages[0].url, 'https://news.example/story');
});

test('desktop app not running shows a clear message with no install link', () => {
  const fake = createFakeDom();
  fake.setRespond(() => ({ status: 'not_running', message: 'PakGrab is not running.' }));
  fake.makeVideo();
  fake.scan();
  const button = overlayButton(fake).layer.children[0];
  button.dispatch('click', { preventDefault() {}, stopPropagation() {} });
  assert.equal(button.textContent, 'Open PakGrab');
  const banner = fake.overlays()[0].shadowRoot.children.find((child) => child.className === 'pakgrab-banner');
  assert.equal(banner.classList.contains('pakgrab-show'), true);
  const text = banner.children.find((child) => child.className === 'pakgrab-banner-text');
  assert.match(text.textContent, /Open the PakGrab desktop app/);
});

test('missing native host shows install link and message', () => {
  const fake = createFakeDom();
  fake.setRespond(() => ({
    status: 'not_installed',
    message: 'PakGrab desktop app was not found. Install it and run the native host installer.',
    installUrl: 'https://github.com/DevUs-lab/PakGrab/releases/latest',
  }));
  fake.makeVideo();
  fake.scan();
  const button = overlayButton(fake).layer.children[0];
  button.dispatch('click', { preventDefault() {}, stopPropagation() {} });
  assert.equal(button.textContent, 'Get PakGrab');
  const banner = fake.overlays()[0].shadowRoot.children.find((child) => child.className === 'pakgrab-banner');
  const link = banner.children.find((child) => child.tagName === 'A');
  assert.ok(link);
  assert.equal(link.href, 'https://github.com/DevUs-lab/PakGrab/releases/latest');
  const text = banner.children.find((child) => child.className === 'pakgrab-banner-text');
  assert.match(text.textContent, /native host installer/);
});
