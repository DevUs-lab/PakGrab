# PakGrab: Plan 2 — Universal Downloader (IDM-style)

Plan 2 is the next stage after `plan.md` (v0.1.0). It keeps every existing
PakGrab feature and adds the owner's "download every file and video, with
IDM-like features" goal. Existing code stays unless a job below changes it.

## 0. Owner's requirements

1. Download **every file and every video** — not only video pages.
2. **IDM-like features**: multi-connection segmented downloads, pause/resume,
   queue, speed control, browser download capture, right-click menu.
3. Works on **Android, Windows and Linux**.
4. User can pick **video quality / resolution** (already done for video; keep
   and verify).
5. Browser **Download button over videos** (already done; keep and verify).
6. On **mobile**, sharing a video or file link downloads it.
7. Works **even on a VPN** (no crashes, clear messages, safe retries; never
   bypass DRM or fake unblocking).
8. Test every small thing; next job starts only after the current job's
   tests pass 100%. Never weaken/delete a test to pass.
9. Commit and push after every finished, understandable job.
10. Ask the owner when anything is unclear.

## 1. Work loop

Same loop as `plan.md` section 0.1. For each job:
1. Implement only that job.
2. Add/update tests and run the component's full suite:
   - Desktop: `cd desktop; .\gradlew.bat test`
   - Extension: `cd extension; npm test; npm run verify`
   - Android: `cd android; .\gradlew.bat testDebugUnitTest lintDebug`
3. Fix failures and rerun everything before moving on.
4. Update the job checkbox and the progress log here.
5. Check the diff for secrets, commit (one job per commit), push
   `origin main`, confirm the push.
6. Continue to the next job.

Stop and ask the owner if a check needs a real device/browser that is not
available, a decision is needed, the same failure survives 3 attempts, or a
push fails.

Rules: no shell for URLs, validate http/https links, sanitize filenames,
redact secrets, no telemetry/server/accounts, no IDM/FDM code or assets, no
DRM bypass, no release tag/publish without owner approval.

## 2. What already exists (do not rebuild)

- Android (Kotlin/Compose/Room/Hilt): share sheet → `ShareActivity` /
  `ShareIntentHandler` → `DownloadBottomSheetViewModel` → `DownloadQueue` →
  `DownloadWorker` → `DownloadEngine` (youtubedl-android 0.18.1), private
  YouTube cookies, `VideoQuality`, `VpnStatus`, `DownloadErrorMessages`.
- Desktop (Compose Multiplatform): `AppRuntime`, `DownloadController`,
  `YtDlpDownloadEngine`, `VideoInfoService`, `VideoQuality`, `AppBridgeServer`
  / `LoopbackBridgeClient`, `SettingsStore` / `DownloadStore` (JSON),
  `ErrorMessages`, `VpnDetector`, `NetworkWatcher`, UI in `PakGrabApp.kt`.
- Extension (MV3): video overlay button (`content.js`), background native
  bridge (`background.js`), popup, native-host installers, Node tests.
- Packaging, CI, website, release workflow, icons.

## 3. What is missing (the Plan 2 gaps)

| Need | Current state |
|---|---|
| Multi-connection HTTP file engine (any file) | Only yt-dlp; desktop has `--http-chunk-size` but no true segmented resume of arbitrary files |
| File mode / routing | `DownloadMode` only has `MP4`, `MP3` |
| Speed limiter | Not implemented |
| Browser download capture | Not implemented |
| Right-click "Download with PakGrab" | Not implemented |
| Protocol `mode` / `referrer` / `filename` | Not implemented; bridge only takes `url` + video mode |
| Android direct file links | Share flow always fetches video metadata first |
| Android chunked direct HTTP | No `--http-chunk-size` |

## 4. Scope

In scope for v0.2 direction:
- Desktop direct HTTP engine (segmented, resumable, retried, throttled).
- Routing + `DownloadMode.FILE` + auto-detection of direct links.
- Desktop speed limiter setting.
- Extension: browser download capture + right-click menus + protocol fields.
- Android: direct file links, chunked HTTP, VPN/network handling for files.
- Tests, docs, CHANGELOG at the end.

Deferred (ask owner first): site grabber, "download all links on page" batch,
scheduler, auto category folders, FTP/SFTP, torrents, store publishing,
code signing.

## 5. Design

### 5.1 Direct HTTP engine (desktop, new package `engine/direct` or files in `engine`)

- `DirectFileDetector`: pure URL classifier. Known direct-file extensions
  (archives, documents, installers, disk images, audio, video, images,
  fonts) → direct file; everything else → yt-dlp. Helpers:
  `fileExtension(url)`, `fileNameFromUrl(url)`, `isDirectFileUrl(url)`.
- `DirectFileName`: `resolve(contentDisposition, url, suggestedName?)` —
  priority: `Content-Disposition` (`filename*=UTF-8''…` RFC 5987 first, then
  `filename=`), suggested name from extension, URL path, fallback
  `"download"`. Always strip path components and run `FilenameSanitizer`.
  `uniqueTarget(dir, name)` adds ` (1)`, ` (2)`… before the extension and
  also avoids colliding with existing `.pakgrab-part` / `.pakgrab-part.json`.
- `DirectHttpDownloadEngine : DownloadEngine` using `java.net.http.HttpClient`:
  - Probe with `GET` + `Range: bytes=0-0` (works even when HEAD is blocked):
    read status, `Content-Range`/`Content-Length`, `Accept-Ranges`,
    `Content-Disposition`, `ETag`, `Last-Modified`, `Content-Type`.
    - HTML page response for a forced file download → clear error.
    - Size + ranges → segmented download.
    - No ranges or unknown size → single-stream download.
  - Segments: count = `min(connections, ceil(size / MIN_SEGMENT))` where
    connections comes from `fragmentConnections` (1–32) and
    `MIN_SEGMENT = 1 MiB`; each segment issues its own Range request and
    writes at its offset with `RandomAccessFile`; each segment retries
    transient errors (timeout, reset, 5xx, 429) with small backoff, fails
    fast on 403/404.
  - Resume: partial file `<name>.pakgrab-part` + metadata JSON
    `<name>.pakgrab-part.json` (url, final path, total size, validator =
    ETag/Last-Modified, segment ranges + done bytes). On resume verify
    validator/size/layout; mismatch → discard and restart. Pause/stop closes
    handles and keeps part files; completed download atomically becomes the
    final file and part files are removed.
  - Progress via existing `EngineListener`/`ProgressUpdate` (percent, speed,
    ETA); `onFilePath` when finalized; `onExit(0)` or error text.
  - Throttle: optional `speedLimitBytesPerSec` (0 = unlimited), sleep between
    small write chunks; actual speed reported.
  - Optional `referrer` header (validated http/https) for sites that need it.
  - Errors classified with existing `ErrorMessages` (403/404/429/network);
    network errors keep partial files so controller can auto-resume.
- `RoutingDownloadEngine : DownloadEngine`: `DownloadMode.FILE` → direct
  engine, `MP4`/`MP3` → yt-dlp.
- Model changes: `DownloadMode.FILE`; `EngineRequest` gains
  `referrer: String? = null`, `suggestedFilename: String? = null`,
  `speedLimitBytesPerSec: Long = 0`; `DownloadRecord` stores optional
  `referrer`/`suggestedFilename`? (keep JSON back-compat; unknown `mode`
  falls back to `MP4`). `YtDlpArguments` only handles MP4/MP3 (FILE never
  reaches it).
- `AppSettings.speedLimitKbps` (0 = unlimited; persisted; Settings UI).
  yt-dlp gets `--limit-rate <N>K`; direct engine gets bytes/sec.

### 5.2 Bridge / native protocol

`background.js` sends `{ action: "download", url, mode?, referrer?, filename? }`
through the native host wrapper. Desktop `AppBridgeServer` validates:
- `mode`: `video` (default) | `file` | `auto`; unknown → error.
- `auto`: `DirectFileDetector.isDirectFileUrl(url)` → FILE else MP4.
- `referrer`: optional http/https URL only (else ignored/error).
- `filename`: optional, sanitized, only a single path segment.
Old `{ action:"download", url }` still means video. `LoopbackBridgeClient`
passes the fields through unchanged; `NativeHostCli` already forwards JSON.
`DownloadController`/`AppRuntime` accept optional referrer/suggestedFilename.

### 5.3 Extension

- `manifest.json` permissions: add `downloads`, `storage`, `contextMenus`
  (`verify.mjs` updated). No host permissions / remote requests.
- Download capture (`background.js`):
  - `chrome.storage.local` key `captureDownloads` (default `true`). Popup
    checkbox toggles it with a short explanation.
  - Listen `chrome.downloads.onCreated`: ignore non-http(s) URLs, items from
    this extension, non-file/unknown? (send all http(s) downloads); when
    enabled send `{ action:'download', url, mode:'file', filename, referrer }`.
  - Only if response `status === 'ok'`, call `chrome.downloads.cancel(id)`
    (and `erase` after it finishes/errors) to remove the browser copy. If
    `not_running`/`not_installed`/error, leave the browser download running.
  - Avoid re-processing the same download id; skip while a cancel is pending.
- Context menus (`chrome.contextMenus`, created on `onInstalled` and startup):
  - "Download link with PakGrab" (`linkUrl`, mode `auto`)
  - "Download media with PakGrab" (`videoUrl`/`audioUrl`/`srcUrl`, mode `auto`)
  - "Download this page with PakGrab" (`pageUrl`, mode `video`)
  Click handler validates URLs and uses the same native send path; builds
  `{ mode, referrer: pageUrl when different from url, filename? }`.
- Keep overlay button behavior unchanged (page URL, video mode).
- Node tests with mocked `chrome` (`downloads`, `storage`, `contextMenus`)
  for toggle on/off, non-http ignored, cancel only on ok, browser download
  left alone on not_running/error, context menu clicks, invalid payloads.

### 5.4 Android

- Add a Kotlin `DirectFileDetector` (same extension list, pure object) and
  test it.
- In `DownloadBottomSheetViewModel.loadVideoInfo(url)`: if the URL is a
  direct file link, skip `VideoInfoFetcher` and go straight to a Loaded/File
  state (title from URL filename, no quality dropdown, MP4/MP3 toggles not
  needed) so the sheet can show "Download file" immediately.
- Download enqueue for direct files: format selector `best` (yt-dlp generic
  extractor) and `DownloadRequestBuilder` must not force
  `--merge-output-format mp4` for that? (verify: passing `best` + merge is
  harmless, but test on device; `DownloadFormat` may need a `DIRECT` marker
  or treat `best` as non-audio). `DownloadWorker` rename/export path stays.
- Add `--http-chunk-size 10M` in `DownloadRequestBuilder.buildDownload`
  (desktop already uses it). Verify youtubedl-android 0.18.1 accepts it and
  device downloads still work; revert only with a recorded reason if not.
- Direct file failures use `DownloadErrorMessages` (network/VPN aware);
  partial files keep resuming through existing PAUSED worker logic.
- Tests: unit tests for detector, ViewModel direct-file path, request builder;
  device smoke with a shared direct file link when a phone is attached.

### 5.5 Testing approach

- Desktop direct engine tests use JDK `com.sun.net.httpserver.HttpServer`
  inside JUnit (no internet): range/no-range, 206/200, Content-Disposition,
  403/404/429, changed ETag, slow/reset stream, pause/resume, no overwrite,
  speed throttle. Tests must compare SHA-256 of output with source.
- Extension tests use Node `node:test` and fake `chrome` objects.
- Android tests use JUnit for pure logic; device checks via adb when attached.
- Never claim a real-device/browser check passed unless it was actually run.

## 6. Jobs and progress

Mark `[x]` only after implementation + tests pass + commit + push. Add the
commit hash and test evidence to the log in section 7.

### Phase A — Desktop direct HTTP engine
- [x] A1 `DirectFileDetector` + `DirectFileName` (+ unit tests). (commit
  75184c2; `DirectFileDetectorTest` 3 + `DirectFileNameTest` 4 pass; full
  desktop suite 105 tests, 0 failures)
- [x] A2 `DirectHttpDownloadEngine` segmented/resumable/retried engine
  (+ local-HTTP-server tests covering all cases in 5.5). (commit 2811db1;
  also added optional `referrer`/`suggestedFilename`/`speedLimitBytesPerSec`
  fields to `EngineRequest` here; full desktop suite 122 tests, 0 failures)
- [x] A3 `DownloadMode.FILE`, `RoutingDownloadEngine`, JSON/controller/
  AppRuntime wiring, back-compat (+ tests). (commit af8ac55; full desktop
  suite 134 tests, 0 failures)
- [x] A4 Desktop UI: File mode + auto-detect direct links (skip info fetch,
  file card) (+ tests/build). (commit bd2e405; full desktop suite 141 tests,
  0 failures, `assemble` passes)
- [x] A5 Desktop speed limiter setting (persist, UI, yt-dlp `--limit-rate`,
  direct engine throttle) (+ tests). (commit c45811f; full desktop suite 144
  tests, 0 failures)
- [x] A6 Direct engine VPN/network robustness tests: network error classified
  NETWORK, partial kept, auto-resume after reconnect, VPN-aware message.
  (commit 72d2893; full desktop suite 147 tests, 0 failures)

### Phase B — Bridge and extension
- [x] B1 Native/bridge protocol `mode`/`referrer`/`filename` validation,
  `auto` routing, back-compat (+ desktop tests). (commit dee6eec; full
  desktop suite 149 tests, 0 failures)
- [x] B2 Extension browser download capture + popup toggle (+ Node tests +
  verify + package). (commit cb78fee; extension tests 28 pass, `verify` OK,
  `package` builds both zips)
- [x] B3 Extension context menus (+ Node tests + verify + package).
  (commit 0875332; extension tests 33 pass, `verify` OK, `package` builds
  both zips)
- [x] B4 Real-browser smoke (Edge/Chrome/Brave/Firefox whichever available);
  record exact steps/results, mark pending if no browser. (Edge
  159.0.4402.78 and Brave Chrome/159.0.8154.113 headless=new passed; details
  in progress log; Chrome stable ignored `--load-extension`, Firefox not
  installed)

### Phase C — Android universal links
- [x] C1 Android direct-file share path: detector + skip metadata fetch +
  enqueue `best` (+ unit tests + device smoke if attached). (commit 4016719;
  Android unit tests 137 pass, `lintDebug` OK; device smoke on attached
  Infinix X6837 passed: share sheet showed Direct file / main.zip /
  Download file, download completed and exported to Downloads/PakGrab)
- [x] C2 Android `--http-chunk-size 10M` in `DownloadRequestBuilder` (+
  tests + device verification if attached; revert with reason if broken).
  (commit 9fc0967; Android unit tests 138 pass, `lintDebug` OK; device smoke
  downloaded icon128.png with matching SHA-256)
- [x] C3 Android direct-file network/VPN errors and resume (+ tests + device
  check if attached). (commit 3d00ff8; Android unit tests 140 pass, `lintDebug`
  OK; device smoke on attached Infinix X6837: mid-download connection drop
  classified NETWORK_ERROR, airplane-mode reconnect logged RESUMED and
  finished with matching SHA-256)

### Phase D — Finish
- [x] D1 Update README, website, CHANGELOG and release notes for Plan 2
  features (no version tag/publish without owner approval). (commit a8bb038;
  README features/install/limits, website copy/cards/FAQ, CHANGELOG
  `[Unreleased]` section, draft `docs/release-notes-v0.2.0.md`, extension
  native-messaging README; version strings, tags and builds untouched)
- [x] D2 Full regression: desktop `test` + build, extension `test`/`verify`/
  `package`, Android `testDebugUnitTest`/`lintDebug`/`assembleDebug` (+
  connected tests if device attached); ask owner for manual browser/device
  checks. (commit 94ee3f7; desktop 149 tests, extension 33 tests + verify +
  package, Android unit 140 tests + lint/assemble/androidTest compile + 20
  connected instrumentation tests on Infinix X6837 passed; details in
  progress log)

## 7. Progress log

- 2026-12-31: `plan.md` and `plan2.md` rewritten cleanly at the owner's
  request (commit 76f8fde). Draft files from the earlier attempt were
  deleted; Plan 2 work restarted from zero at job A1. Baseline before
  restart: desktop `gradlew test` passes, extension `npm test` (15) +
  `verify` pass; owner's phone attached via adb.
- 2026-12-31: A1 done (commit 75184c2). Added `DirectFileDetector` (URL
  path extension classification, decoded filename extraction) and
  `DirectFileName` (Content-Disposition RFC 5987/plain parsing, priority
  header > suggested > URL > fallback, path stripping, sanitizer, Windows
  reserved names, unique ` (n)` target avoiding existing files and
  `.pakgrab-part`/`.pakgrab-part.json`). Tests: desktop full suite 105
  tests, 0 failures.
- 2026-12-31: A2 done (commit 2811db1). Added `DirectHttpDownloadEngine`
  (Range probe with 416/empty-file fallback, segmented parallel Range
  downloads with per-segment retry/backoff, `.pakgrab-part` +
  `.pakgrab-part.json` resume with ETag/Last-Modified/size validation and
  fresh restart on change, no-range single-stream fallback, HTML-page
  rejection, Content-Disposition/suggested/URL naming with no-overwrite
  unique targets, referrer header, global speed throttle, progress/speed/ETA,
  VPN-aware 403 / 404 / 429 / 5xx messages, network errors classified as
  NETWORK). Added `LocalTestServer` (JDK HttpServer, ranges/no-range/status
  injection/connection reset/slow chunks/concurrency tracking) and 17
  engine tests (parallel ranges + content, no-range fallback, pause + resume
  with less data served, ETag-change restart, 403/404/429, Content-
  Disposition name, no overwrite, HTML rejection, empty file, throttle,
  connection reset retry, 500 range retry, network error, referrer +
  suggested name, segment planner). Full desktop suite 122 tests, 0 failures.
- 2026-12-31: A3 done (commit af8ac55). Added `DownloadMode.FILE`,
  `DownloadRecord.referrer`/`suggestedFilename` (JSON round-trip, legacy
  records default to MP4/null, unknown mode falls back to MP4),
  `RoutingDownloadEngine` (FILE → direct engine, MP4/MP3 → yt-dlp),
  `YtDlpArguments` rejects FILE, `DownloadController.enqueue` accepts
  referrer/suggestedFilename (invalid referrer dropped) and forwards them to
  `EngineRequest`, and `AppRuntime` wires `RoutingDownloadEngine` with
  `DirectHttpDownloadEngine` and passes the new fields through `submitUrl`.
  Tests: `RoutingDownloadEngineTest` (4), YtDlpArguments FILE rejection,
  Stores FILE round-trip + legacy/unknown-mode back-compat, controller
  referrer/filename wiring + FILE network retry, runtime end-to-end FILE
  download through local HTTP server. Full desktop suite 134 tests, 0
  failures.
- 2026-12-31: A4 done (commit bd2e405). Downloads screen now has a File mode
  button, auto-selects File for direct-file links (and reverts an automatic
  selection when the link changes, while keeping a manual File choice), skips
  video info fetching in File mode, shows a direct-file preview row, and
  passes no quality format for File downloads. Added a FILE badge on queue
  cards, filename-based titles for file cards/history, and readable mode
  labels. Extracted pure logic to `DownloadInputLogic` with 7 unit tests
  (`DownloadInputLogicTest`: auto-select, revert/manual, invalid links, info
  fetch gating, format selection, preview name sanitizing). Full desktop
  suite 141 tests, 0 failures; `.\gradlew.bat assemble` passes.
- 2026-12-31: A5 done (commit c45811f). Added `AppSettings.speedLimitKbps`
  (0 = unlimited, persisted in settings JSON with legacy fallback and
  clamping 0..1,000,000), a Settings "Speed limit" card (Unlimited / 256 KB/s
  / 512 KB/s / 1 MB/s / 2 MB/s / 5 MB/s / 10 MB/s), controller conversion to
  bytes/sec passed in `EngineRequest` for both video and file downloads,
  direct-engine throttle use (already implemented in A2), and yt-dlp
  `--limit-rate <N>K` (rounded up to whole KB, clamped; omitted when
  unlimited). Tests: settings persistence/clamp/legacy default, yt-dlp
  argument limit-rate on/off/clamp, engine passes limit-rate from request,
  controller passes 512 KB/s to MP4 and FILE requests and 0 when unlimited.
  Full desktop suite 144 tests, 0 failures.
- 2026-12-31: A6 done (commit 72d2893). `LocalTestServer` can bind a fixed
  port so tests can stop and restart a server on the same URL. Added tests:
  mid-download network loss leaves `.pakgrab-part` + metadata with saved
  segment progress, reports "Network error" classified NETWORK with the
  friendly Retry/partial-kept message, and a fresh engine resumes from the
  partial file after the server returns on the same port serving less than
  the full file; mid-download HTTP 403 fails fast without retry with the
  VPN-aware blocked message (active and inactive VPN variants); full
  controller integration where a FILE download fails on a refused connection
  and `onNetworkRegained()` completes it after the server starts. Full
  desktop suite 147 tests, 0 failures.
- 2026-12-31: B1 done (commit dee6eec). Added `BridgeProtocol` shared by the
  native-messaging host and loopback bridge: `mode` defaults to video
  (`{action:"download", url}` still works), accepts `video`/`file`/`auto`
  (auto = FILE for `DirectFileDetector` matches, else MP4), rejects unknown
  modes; optional `referrer` must be a valid http/https URL else error;
  optional `filename` must be a single path segment (rejects `/`, `\`, `.`,
  `..`, control chars) and is sanitized. `LoopbackBridgeClient` forwards
  url/mode/referrer/filename; `AppBridgeServer` validates the same fields;
  `AppRuntime` bridge enqueues with the resolved mode, referrer, suggested
  filename and uses the filename as the FILE title. Invalid requests get
  error responses without enqueueing. Tests: native host framing/back-compat,
  mode/auto/referrer/filename parsing and sanitizing, invalid mode/referrer/
  filenames, loopback auth + field round-trip + rejection of bad fields, and
  runtime end-to-end FILE download through the real loopback bridge with
  referrer header and filename. Full desktop suite 149 tests, 0 failures.
- 2026-12-31: B2 done (commit cb78fee). Added `downloads`, `storage` and
  `contextMenus` permissions (and `verify.mjs` requires them). Background now
  listens to `chrome.downloads.onCreated` and, when `captureDownloads` is not
  `false` (default on), sends `{action:"download", url, mode:"file", referrer,
  filename}` via the native host; URL validated http/https, own-extension
  downloads and duplicate ids ignored, filename reduced to its base name,
  invalid/identical referrers omitted. Browser copy is cancelled only after
  `status:"ok"` and erased once it finishes/interrupts (or immediately if
  cancel fails because it already finished); `not_running`/`not_installed`/
  errors leave the browser download alone. Popup has a "Capture browser
  downloads" checkbox persisted in `chrome.storage.local` with explanation.
  Also forwards optional mode/referrer/filename from extension messages with
  validation. Added popup tests with a fake DOM and 8 background capture tests
  (toggle on/off, non-http/own/duplicate ids, cancel only on ok, left alone on
  not_running/error, cancel failure erase). Extension tests 28 pass; `verify`
  OK; `package` builds Chrome and Firefox zips.
- 2026-12-31: B3 done (commit 0875332). Background registers three context
  menus on install and startup (after `removeAll`): "Download link with
  PakGrab" (`link` context, mode `auto`), "Download media with PakGrab"
  (`video`/`audio`, `srcUrl`/`videoUrl`/`audioUrl`, mode `auto`), and
  "Download this page with PakGrab" (`page`/`frame`, page URL or tab URL, mode
  `video`). Clicks validate http/https URLs (non-http/blob/invalid ignored),
  omit referrer when equal to the URL, and use the same native send path;
  unknown ids and invalid payloads are ignored. Tests cover menu registration
  on both events, link/media/page clicks and referrer rules, and invalid URLs,
  blob media, unknown ids and tab URL fallback. Extension tests 33 pass;
  `verify` OK; `package` builds both zips.
- 2026-12-31: B4 done (real-browser smoke). Available browsers: Chrome
  159.0.8154.113, Edge 159.0.4402.78, Brave (Chrome/159.0.8154.113); Firefox
  not installed. Ran a temporary Node CDP script that launched each browser
  with `--headless=new --user-data-dir=<temp> --load-extension=
  extension/dist/chrome --disable-extensions-except=<same>` against a local
  HTTP server (smoke page with a 640x360 `<video>` and a download link, plus
  a 64 KiB zip). Note: Chrome stable now ignores `--load-extension` in this
  mode (browser policy), so Chrome could not be smoke-tested this way; Edge
  and Brave both passed:
  - Popup `chrome-extension://himefljaniiinhkedhbgeagiidmicoeh/popup/
    popup.html` loaded, title `PakGrab`, capture checkbox default checked,
    explanation text present; toggling off wrote
    `{captureDownloads:false}` and showed "Browser downloads will stay in
    the browser.", toggling on wrote `{captureDownloads:true}`.
  - Service worker `background.js` target loaded with permissions
    `activeTab`, `nativeMessaging`, `downloads`, `storage`, `contextMenus`;
    `chrome.downloads`/`storage`/`contextMenus` present;
    `registerContextMenus()` ran with no `lastError`; 0
    `Runtime.exceptionThrown` and no error/warning log entries.
  - Content script overlay appeared on the local HTTP page ("Download"
    button `display:block`); clicking it sent the page URL through the real
    background + installed native host with the desktop app closed and showed
    "Open PakGrab" plus the banner "Open the PakGrab desktop app, then try
    again.".
  - Clicking the browser download link while the desktop app was closed left
    the browser copy intact: `smoke.zip` downloaded fully (65536 bytes) with
    matching SHA-256, confirming capture does not cancel on `not_running`.
  Still pending manual/real-app checks: successful capture cancel+erase with
  the desktop app running (covered by mocked-chrome unit tests), native
  context-menu click via GUI, and Firefox (not installed).
- 2026-12-31: C1 done (commit 4016719). Added Android `DirectFileDetector`
  (same extension list and URL filename helpers as desktop), `DownloadFormat.DIRECT`
  (`"best"`) plus `isDirectFile`, and a pure `SheetEntry` helper used by
  `DownloadBottomSheetViewModel`: direct-file links skip `VideoInfoFetcher`
  and show a new `SheetUiState.DirectFile` bottom-sheet state ("Direct file",
  URL filename title, folder chip, "Download file" button, no quality or
  MP4/MP3 controls); enqueueing creates a QUEUED record with format `best`.
  `DownloadRequestBuilder` for `best` sets `-f best` and omits
  `--merge-output-format mp4` and audio options. Device smoke found two
  finalize issues and they were fixed: yt-dlp's generic extractor can write
  `unknown_video` for direct links, so `DownloadOutput.resolveExtension` uses
  the URL path extension (pdf/zip/...) for direct files, and
  `DownloadOutput.baseNameFor` drops a duplicate extension from titles like
  `main.zip` so the saved file is `main.zip`, not `main.zip.zip`. Tests:
  `DirectFileDetectorTest` (3), `SheetEntryTest` (5), `DownloadFormatTest`
  direct marker, `DownloadRequestBuilderTest` direct options, `DownloadOutputTest`
  base name/resolve extension. Android `testDebugUnitTest` 137 tests, 0
  failures; `lintDebug` passes. Device smoke (Infinix-X6837 via adb, debug
  arm64 APK): shared `https://github.com/DevUs-lab/PakGrab/archive/refs/heads/main.zip`
  via ACTION_SEND; UI dump showed "Direct file", "main.zip", "Download file";
  tapping Download file completed the worker and exported to
  `/sdcard/Download/PakGrab/main.zip` (487585 bytes) with the app-private copy
  named `main.zip` and SAVED/COMPLETED log entries. W3C dummy.pdf was rejected
  by Cloudflare 403 for yt-dlp, so GitHub archive zip was used. Device note:
  this Infinix firmware's Hibernation (`Hiber/sceneManager`) froze the app uid
  a few seconds after `ShareActivity` closed even with the foreground service
  running, cancelling WorkManager work; the smoke was completed with
  `MainActivity` kept in the foreground after tapping Download. Background
  reliability on that OEM freeze behavior remains a device-specific caveat.
- 2026-12-31: C2 done (commit 9fc0967). `DownloadRequestBuilder.buildDownload`
  now passes `--http-chunk-size 10M` (`HTTP_CHUNK_SIZE = "10M"`) for video,
  audio and direct-file downloads. Tests updated/added in
  `DownloadRequestBuilderTest`: chunk size present on the standard request,
  present on direct files, and passed as a single option/value pair on resume.
  Android `testDebugUnitTest` 138 tests, 0 failures; `lintDebug` passes.
  Device smoke on the attached Infinix-X6837 (fresh install of debug
  arm64 APK): shared `https://raw.githubusercontent.com/DevUs-lab/PakGrab/main/extension/icons/icon128.png`,
  UI showed Direct file / icon128.png / Download file, download completed,
  exported `/sdcard/Download/PakGrab/icon128.png` (939 bytes) with SHA-256
  matching the repository file (`A7E3F902...3EF897`), confirming
  youtubedl-android 0.18.1 accepts the option and device downloads still work.
  No revert needed.
- 2027-01-01: C3 done (commit 3d00ff8). `DownloadErrorMessages.classify` now
  maps direct-file network failures to `NETWORK`: failed to establish a new
  connection, connection reset/refused, name/service not known, nodename nor
  servname, no address associated with hostname, temporary name-resolution
  failure, EOF occurred, remote disconnected, and HTTP 5xx. HTTP 403 stays
  `VPN_OR_BLOCKED` and uses the VPN-aware blocked message; 404 stays `UNKNOWN`
  with the original text. `DownloadWorker` already marks `NETWORK` errors
  PAUSED with the network message and keeps the record so the connectivity
  callback re-enqueues it with resume=true. Tests added in
  `DownloadErrorMessageTest`: `directFileNetworkErrorsAreClassifiedAsNetwork`
  and `directFile403UsesVpnAwareMessageBut404StaysGeneric`. Android
  `testDebugUnitTest` 140 tests, 0 failures; `lintDebug` passes.
  Device smoke on the attached Infinix-X6837 with a local Node HTTP server
  (adb reverse port 8765, 3 MiB deterministic `file.zip`): the server dropped
  the first connection after 512 KiB and rejected retries; the worker logged
  `STARTED` then `NETWORK_ERROR` (classified as NETWORK) with the record
  PAUSED. After switching the server to success and toggling airplane mode to
  regain connectivity, the log showed `RESUMED`, `SAVED` and `COMPLETED`; the
  app-private and exported files were 3145728 bytes with SHA-256
  `99f1e184...4b88f3` matching the source file. Note: with
  `--http-chunk-size 10M`, yt-dlp restarted the transfer from byte 0 after the
  failed chunk (server saw a fresh request without a resume offset), so
  "resume" here means the download job re-ran and completed with the correct
  file, not byte-offset continuation.
- 2027-01-01: D1 done (commit a8bb038). Docs-only job; no version bump, tag or
  publish. Updated `README.md` (video and file downloader, Plan 2 features,
  install steps, extension capture/menus and honest limits, `plan2.md` in the
  project tree), `website/index.html` (title/meta/JSON-LD, hero, File pill,
  new "Any file, not just video" and "Download capture & right-click" cards,
  extension bullets, steps and FAQ; download section now states latest
  pre-release is v0.1.0 and Plan 2 features are in source for the next
  pre-release), `CHANGELOG.md` (`[Unreleased]` Plan 2 section with added,
  changed and known limitations), new draft
  `docs/release-notes-v0.2.0.md` (marked not released yet; expected v0.2.0
  artifact names, install steps, limits, owner test checklist), and
  `extension/native-messaging/README.md` (message fields, capture toggle,
  right-click menus and test steps). Version strings in Gradle/manifest/
  website/README were intentionally left at v0.1.0 until owner approval.
- 2027-01-01: D2 done (commit 94ee3f7). Full regression passed:
  - Desktop: `.\gradlew.bat test assemble` -> 149 tests, 0 failures/errors,
    assemble OK.
  - Extension: `npm test` -> 33 tests pass; `npm run verify` OK;
    `npm run package` builds the Chrome/Edge/Brave and Firefox zips.
  - Android: `testDebugUnitTest` -> 140 tests, 0 failures/errors;
    `lintDebug`, `assembleDebug`, `compileDebugAndroidTestKotlin` and
    `connectedDebugAndroidTest` all pass; 20 connected instrumentation tests
    passed on the attached Infinix X6837 (Android 13): ShareFlowTest 10,
    DatabaseTest 9, PauseResumeTest 1.
  - Connected-test fixes: `ShareFlowTest` no longer launches a live
    `ShareActivity` in a class-wide rule (removed the class-level
    `ActivityScenarioRule`, launch the sheet only in its own test, and observe
    finish-on-create activities through the lifecycle monitor so the assertion
    does not race with `onActivity` on a destroyed activity). `PauseResumeTest`
    exposed a real foreground-service race: `DownloadQueue.pause()` called
    `stopService` while the `startForegroundService` request was still pending,
    which Android reported as `ForegroundServiceDidNotStartInTimeException` and
    killed the app. `DownloadService` now defers a stop requested before its
    `onCreate` has called `startForeground` (and a new start request clears the
    deferred stop), and the queue routes stops through that helper. The full
    Android run now passes from a clean install.
  - Manual checks still available to the owner if wanted (not blocking the
    automated regression): real-browser capture cancel+erase with the desktop
    app running, native context-menu click via GUI, and Firefox (not
    installed). Earlier device/browser smoke evidence is recorded in B4 and
    C1-C3, including the Android byte-offset resume caveat and OEM freeze
    caveat.
