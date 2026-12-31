# PakGrab: Plan 2 — Universal Downloader (IDM-style)

This file is the working plan for the next version of PakGrab. It builds on
`plan.md` and does not replace it. Read `plan.md` first for product rules,
privacy/security rules and the work loop, then read this file.

## 0. Owner's request (2026-12-31)

Make PakGrab able to:

1. Download **every file and every video** (not only video pages).
2. Have **IDM-like features**: multi-connection/segmented downloads, resume,
   pause, queue, speed control, browser download capture, right-click menu.
3. Work on **Android, Linux and Windows** (same features where the platform
   allows it).
4. Let the user pick **different video resolutions / pixels** (720p, 1080p,
   4K, etc.) — already started in plan.md (Android + desktop video quality).
5. Show a **Download button on top of videos in the browser** — already in
   plan.md; keep it and improve it.
6. On **mobile**, the user shares a video/file link and PakGrab downloads it.
7. Work correctly **even when the user is on a VPN** (do not break, explain
   blocks, retry safely, never bypass DRM or pretend to unblock sites).
8. **Test every small thing**; move to the next job only after the current
   job's tests pass 100%. Never weaken or delete a test to make it pass.
9. **Commit and push** after every understandable/necessary finished job.
10. **Ask the owner** when anything is unclear. Do not guess.

## 1. Work loop (same as plan.md section 0.1)

For every job:
1. Implement the job only (keep the change surgical).
2. Run its automated tests plus the full existing test suite for that
   component (desktop `gradlew test`, extension `npm test` + `npm run
   verify`, Android `gradlew testDebugUnitTest` + `lintDebug` where
   relevant). Add new tests for new behaviour.
3. If anything fails, fix it and rerun everything. Never start the next job
   while a test is failing.
4. Update the job checkbox and add a short note under "Progress log".
5. Check `git status`/diff for secrets, then commit (one job per commit) and
   push to `origin/main`; confirm the push succeeded.
6. Start the next job without waiting, unless something is unclear or needs
   the owner (real device/browser/password/decision).

Rules:
- Never force push, rewrite history, or commit keys/cookies/keystores/tokens.
- Do not change a decision from `plan.md` without asking.
- Do not copy code, icons or assets from IDM, FDM or any other app.
- Do not add a server, accounts, telemetry or external API calls. Everything
  is local.
- Never pass URLs through a shell. Validate every URL (`http`/`https` only)
  and sanitize every filename. Redact secrets in logs/errors.
- Never bypass DRM. Sites that block a VPN IP may still fail; we only retry,
  explain clearly, and tell the user to change server or use split tunneling.
- If a test needs a real device/browser and none is available, write the unit
  tests, mark the device check as pending, and tell the owner in plain words.
- Do not tag or publish a release without the owner's approval.

## 2. Gap analysis (what exists vs what is missing)

Already in the repo (from `plan.md`):
- yt-dlp based video downloads on Android and desktop (Windows/Linux),
  MP4/MP3, playlists, quality/resolution selectors, history, notifications.
- Android share-sheet entry for shared links + bottom sheet with quality.
- Browser extension (MV3) with a Download button on videos and native
  messaging to the desktop app.
- VPN detection, plain-language blocked/VPN messages, network-failure
  classification/retry, YouTube cookie authentication.

Missing for the owner's "IDM-like universal downloader" goal:
- A real **multi-connection segmented HTTP file engine** for arbitrary files
  (zip, pdf, exe, iso, apk, images, direct media links, etc.) with proper
  pause/resume, per-segment retry, no-overwrite naming, Content-Disposition
  filenames.
- **Routing** between the direct file engine and yt-dlp, plus a "file" mode
  in the UI/model.
- **Speed limit** setting (global KiB/s) for both engines.
- **Browser download capture**: takedown/hand-over of normal browser
  downloads to PakGrab (the main IDM feature).
- **Right-click context menu** items on links/media/pages in the browser.
- Extension/native-host protocol fields for file mode, referrer and filename
  (backward compatible).
- **Android direct-file handling** (shared file links without metadata
  fetch), chunked HTTP speed for direct files.
- Desktop app currently receives extension links as MP4 only, without
  metadata/quality prompt; extension only sends the page URL.

## 3. Scope of Plan 2 (v0.2 direction)

In scope:
1. Desktop direct HTTP engine (segmented, resumable, retried, throttled).
2. Engine routing + `DownloadMode.FILE` + auto-detection of direct links.
3. Desktop speed limiter setting.
4. Extension: capture browser downloads (with an on/off toggle), right-click
   "Download with PakGrab" menus, protocol fields (mode/referrer/filename).
5. Desktop bridge accepts and validates the new message fields.
6. Android: direct file links via share sheet, chunked HTTP for direct
   files, VPN/network error handling for them.
7. Tests at every step; docs/CHANGELOG update at the end.

Out of scope for now (ask owner before adding):
- Site grabber / whole-website mirroring, FTP/SFTP, torrents.
- "Download all links on page" batch grabber (can be a follow-up job).
- Scheduler (start at a set time) and automatic category folders (Videos/
  Music/Documents/Programs).
- Browser-store publishing, extension store accounts, code signing.
- Anything that bypasses DRM, logins/paywalls, or a site's VPN block.

## 4. Design notes

### 4.1 Desktop direct HTTP engine
New files under `desktop/src/main/kotlin/com/umairdevus/pakgrab/engine/`:

- `DirectFileDetector.kt`: pure URL classification — known direct file
  extensions (archives, documents, programs, images, audio/video files,
  installers, disk images) → direct file; web/page-like URLs → video/page.
  Used by UI auto-detect, bridge "auto" mode and tests.
- `DirectFileName.kt`: resolves the output filename from `Content-Disposition`
  (`filename*=` RFC 5987 first, then `filename=`), otherwise the last URL path
  segment, otherwise a fallback; sanitizes with existing `FilenameSanitizer`;
  guarantees a unique path by appending ` (1)`, ` (2)`, … instead of
  overwriting.
- `DirectHttpDownloadEngine.kt` implements existing `DownloadEngine`:
  1. Probe: send `Range: bytes=0-0` GET (works even without HEAD support).
     Read status, `Content-Length`, `Content-Range`, `Accept-Ranges`,
     `Content-Disposition`, `ETag`, `Last-Modified`, `Content-Type`.
     - 2xx/206 with size and range support → segmented download.
     - 2xx without range support → single-stream download (still resumable
       only by restarting; show honest progress).
     - `text/html` response for a "file" request → fail with a clear message
       telling the user it is a web page (or let the router use yt-dlp for
       "auto"/pasted links).
  2. Segmented download: split into `connections` (from `fragmentConnections`,
     clamped 1–32; at least 1 MiB per segment) segments, each using its own
     HTTP request with `Range: bytes=start-end` and writing at its offset in
     a `RandomAccessFile`. Default fallback for unknown size = single stream.
  3. Resume: keep `<name>.pakgrab-part` plus `<name>.pakgrab-part.json`
     (url, final path, total size, validator = ETag/Last-Modified, segment
     ranges + done bytes). On resume, verify validators/size/range layout;
     if the remote changed, discard and restart cleanly. Pause/stop closes
     handles promptly, leaving the part files.
  4. Retry: each segment retries transient network errors (timeouts, resets,
     5xx, 429) with small backoff (configurable for tests); permanent errors
     (403, 404, DRM sign-in etc.) fail fast with a clear message.
  5. Progress: reuse existing `ProgressUpdate` (percent, speed, ETA) and
     `EngineListener`; file path reported on finalize. Final file is renamed
     atomically from the part file only when complete; part files cleaned up.
  6. Speed limit: optional `bytesPerSecond` (0 = unlimited); throttle writes
     by sleeping in small chunks; report actual speed.
  7. Security: URL validated with `UrlValidator`; `referrer` header optional
     and validated (http/https only); no shell; redirects allowed (HttpClient
     default) but final URL only used for naming; secret-bearing URLs
     redacted through existing logger.

### 4.2 Routing
- `Models.kt`: add `DownloadMode.FILE` (existing stored records with
  MP4/MP3 keep working; unknown mode falls back to MP4).
- `RoutingDownloadEngine` implements `DownloadEngine`: `FILE` → direct
  engine; `MP4`/`MP3` → yt-dlp engine.
- `EngineRequest` gets optional `referrer: String? = null`,
  `suggestedFilename: String? = null`, `speedLimitBytesPerSec: Long = 0`.
- `DownloadController` passes `speedLimitBytesPerSec` (from settings) and
  `referrer`/`suggestedFilename` if present on the record; direct files do not
  need yt-dlp/FFmpeg/Deno tools.
- Desktop UI: mode selector gets `MP4 | MP3 | File`; when the pasted/detected
  link is a direct file, auto-select `File` and skip the video-info/quality
  fetch (show file link card instead), but the user can still switch.
- Native bridge: `action: "download"`, optional `mode` (`video` | `file` |
  `auto`), `referrer`, `filename`. `auto` uses `DirectFileDetector` (direct
  extension → FILE, otherwise MP4). Invalid mode/referrer are rejected or
  ignored safely; old `{action:"download", url}` still means video.

### 4.3 Extension
- `manifest.json` adds `downloads`, `storage`, `contextMenus` permissions
  (verify.mjs updated to require/allow them).
- Download capture (background.js):
  - Setting `captureDownloads` in `chrome.storage.local` (default `true`,
    toggle in popup with a one-line explanation).
  - `chrome.downloads.onCreated` → ignore non-http(s) URLs (blob/data/file),
    ignore items created by this extension, ignore while capturing disabled.
  - Send `{ action:'download', url, mode:'file', filename, referrer }`.
  - Only if response is `ok`, call `chrome.downloads.cancel(id)` (and
    optionally `erase` after cancel). If app not running/installed/error,
    leave the browser's own download untouched.
  - Avoid duplicate sends/cancel loops; log nothing sensitive.
- Context menus (`chrome.contextMenus`):
  - "Download link with PakGrab" (linkUrl) → mode `auto` (desktop decides
    file vs video).
  - "Download media with PakGrab" (srcUrl for video/audio/image) → mode
    `auto`.
  - "Download this page with PakGrab" (pageUrl) → mode `video`.
  - Recreated on `onInstalled`; click handler validates sender/URLs.
- Popup: add capture toggle (remembered in storage), keep page-download
  button and status/install messaging.
- Unit tests in Node with mocked `chrome` APIs for capture on/off, http(s)
  only, cancel only on ok, fallback when app missing, context menu clicks,
  invalid URLs; `npm run verify` and `npm run package` must pass.

### 4.4 Android
- Shared link handling: if the shared URL is a direct file link (detector),
  skip `VideoInfoFetcher` metadata (which can fail/hang for non-video files)
  and enqueue a direct download record with format `best` (yt-dlp generic
  extractor handles direct files), readable title from URL filename.
- `DownloadRequestBuilder`: add `--http-chunk-size 10M` (parallel HTTP
  chunks for direct files, like desktop). Verify youtubedl-android 0.18.1
  passes it through and still works on device; if unsupported, revert and
  record why.
- Error classification: direct file failures use the same network/VPN-aware
  messages; partial files kept and resumed via existing worker pause/resume.
- Tests: unit tests for detector, request builder, error messages; device
  smoke with a shared direct file link on the attached phone when possible.

### 4.5 Testing tools
- Desktop: JDK `com.sun.net.httpserver.HttpServer` in unit tests for a local
  real HTTP server (range support/no-range, slow/reset streams, Content-
  Disposition, 403/404/429, changed ETag). No internet needed; deterministic.
- Extension: Node `node:test` with mocked `chrome` APIs (pattern already in
  `extension/tests/background.test.mjs`).
- Android: JVM unit tests for pure logic; instrumented/device smoke only
  when a phone is attached via `adb`.

## 5. Phases and jobs

Mark `[x]` when the job is implemented, tested 100% (for that component),
committed and pushed. Add the commit hash and test evidence to the progress
log below.

### Phase 1 — Plan
- [x] 1.1 Write `plan2.md` with all requirements, scope, design and the
  work loop; commit and push. (commit 07c224a)

### Phase 2 — Desktop direct HTTP engine (IDM core)
- [ ] 2.1 Direct-file detection + filename resolution core (`DirectFileDetector`,
  `DirectFileName`) with local-server unit tests.
- [ ] 2.2 Segmented resumable HTTP engine (`DirectHttpDownloadEngine`) with
  full unit tests: hash equality, multiple range requests observed, pause +
  resume, remote-changed restart, no-range single-stream fallback, 403/404/429,
  unique naming / no overwrite, Content-Disposition names, progress/speed.
- [ ] 2.3 `DownloadMode.FILE`, `RoutingDownloadEngine`, `EngineRequest`
  referrer/filename/speed fields, controller + AppRuntime wiring, JSON
  back-compat tests, `YtDlpArguments` FILE handling.
- [ ] 2.4 Desktop UI: File mode + auto-detect direct links, skip video-info
  fetch for direct files, file card/progress; build + tests.
- [ ] 2.5 Desktop speed limiter (`speedLimitKbps` setting, Settings UI,
  yt-dlp `--limit-rate`, direct engine throttle) + tests.
- [ ] 2.6 Direct engine VPN/network robustness: network errors classified as
  NETWORK (auto-retry on reconnect), VPN-aware messages, resume after app
  restart; local interruption tests.

### Phase 3 — Extension universal capture + context menus + bridge
- [ ] 3.1 Bridge/native protocol: `mode` (`video`/`file`/`auto`), `referrer`,
  `filename` validation and routing; old message shape still works; tests.
- [ ] 3.2 Extension download capture (`downloads`, `storage` permissions,
  toggle in popup, cancel only when app accepted, otherwise leave browser
  download alone); Node tests + verify + package.
- [ ] 3.3 Extension context menus (link/media/page → PakGrab); Node tests +
  verify + package; real-browser smoke where possible.

### Phase 4 — Android universal links
- [ ] 4.1 Android direct-file share path (skip metadata for direct links,
  enqueue `best` generic download, readable title) + unit tests + device
  smoke if phone attached.
- [ ] 4.2 Android `--http-chunk-size 10M` for direct HTTP downloads; verify
  on device with a local/large file if possible; revert if unsupported.
- [ ] 4.3 Android direct-file VPN/network error handling + tests + device
  check where possible.

### Phase 5 — Finish
- [ ] 5.1 Update README, website feature list, CHANGELOG, release notes
  (version bump/tag only after owner approval).
- [ ] 5.2 Full regression pass: desktop tests/build, extension tests/
  verify/package, Android unit tests + lint + assembleDebug (+ connected tests
  if device attached); ask owner for manual browser/device checks.

### Deferred — ask owner first
- Scheduler, category folders, batch "download all links on page", site
  grabber, FTP/SFTP, store publishing, code signing.

## 6. Decisions needing owner input
- None yet. When a decision is needed, stop and ask the owner instead of
  guessing.

## 7. Progress log

- 2026-12-31: `plan2.md` created and pushed (07c224a). Baseline checked
  before starting: desktop `gradlew test` passes, extension `npm test`
  (15 tests) + `npm run verify` pass. Owner's phone is attached via adb.
