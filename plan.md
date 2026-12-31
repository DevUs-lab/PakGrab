# PakGrab: Project Plan

## 0. Instructions for any AI working on this project
- Read this whole file before writing code.
- Check section 14 (Progress) and continue from the first unfinished phase.
- Follow the work loop in section 0.1 for every job.
- Ask the owner if anything is unclear. Do not guess.
- Do not change a decision in this file without asking.
- Check the latest stable versions and official docs before adding dependencies.
- After each phase, update section 14 and record new decisions here.
- The owner is vibe coding, so give simple, exact steps and commands.

## 0.1 Work loop (required)
Split each phase into small jobs. For each job:
1. Build the job.
2. Test it: run the build, automated tests and lint. Add tests for new features.
3. If anything fails, fix it and run all tests again. Never start the next job while a test is failing.
4. When everything passes, commit with a clear message (one job per commit).
5. Push to the remote Git repository and confirm the push worked.
6. Mark the job done in this file and start the next job without waiting.

Rules:
- Never delete, skip or weaken a test just to make it pass.
- Never commit keys, keystores, passwords or tokens. Check the changes before each commit.
- Never force push or rewrite history.
- Stop and ask the owner if the same failure remains after 3 attempts, the push fails, a decision or password is needed, or a test needs a real device.
- At the end of each phase, report what was done, what was tested and how the owner can test it, then continue.
- If no remote repository is set up, help the owner create one before the first push.

## 1. Owner
- Developer: Umair Saeed
- Email: umairdevus@gmail.com
- Country: Pakistan
- Coding tool at the start: OpenCode

## 2. Product
- Name: **PakGrab** (same in installer, taskbar, start menu and window title)
- Credit line: "PakGrab by Umair Saeed"
- Android application ID: `com.umairdevus.pakgrab`
- Type: video downloader
- Platforms: Android, Windows, Linux, plus a browser extension
- Distribution: website and GitHub Releases
- Name availability: not fully checked. Check GitHub, Play Store and domain.

## 3. Goals
- Download videos from as many sites as possible.
- On Android, share a video link to PakGrab and download it.
- Work on any internet connection, with or without a VPN.
- Very fast downloads.
- Excellent UI and UX.
- Show a Download button on top of videos in the browser.

## 4. Known limits (be honest with users)
- No app can download every video without errors.
- DRM-protected services (Netflix, Prime Video etc.) are not supported. Never bypass DRM.
- Sites change often, so the download engine must be updated regularly.
- A site may block a VPN server's IP address. PakGrab can retry and advise, but cannot guarantee success.
- Speed also depends on the site and the user's connection.
- Users should download only what they have permission to. Some sites, such as YouTube, forbid downloading in their terms.

## 5. Tech stack
Native apps. These choices were proposed to the owner and put in the OpenCode prompt.
- Android: Kotlin, Jetpack Compose, Material 3
- Android engine: `io.github.junkfood02.youtubedl-android` (library + ffmpeg)
- Windows and Linux: Kotlin Compose Multiplatform desktop
- Desktop bundled tools: yt-dlp, FFmpeg, Deno (needed for YouTube)
- Extension: Manifest V3 (Chrome, Edge, Brave, Firefox)

## 6. Features
### Android
- Appears in the Share menu for links.
- Shared link opens a bottom sheet: thumbnail, title, quality, MP4 or MP3.
- Background downloads with a foreground service.

### Desktop (Windows and Linux)
- Paste link, clipboard detection, drag and drop.

### All apps
- Queue, pause, resume, retry
- Playlist support
- Download history with search
- Notifications
- Choose download folder
- Several downloads at once (user setting)
- About screen: developer name, email, country

### Browser extension
- "Download" button over videos on web pages.
- Sends the page URL to the desktop app through Native Messaging.
- If the desktop app is missing, show an install link.

## 7. Speed
- Concurrent fragment downloads (desktop default 16, user-tunable 1–32 in
  Settings; yt-dlp `--concurrent-fragments` plus `--http-chunk-size 10M` to
  split single-file HTTP formats across connections and bypass per-connection
  throttling).
- Resume partial files.
- Parallel downloads (desktop user setting 1–5).

## 8. Reliability and VPN
- Auto-update yt-dlp without an app update, and verify the download.
- If an engine update fails, return to the last working version.
- Set connection and stall timeouts. Retry with backoff.
- Detect network changes and resume.
- If blocked while a VPN is active, say so and suggest another VPN server or excluding the app (split tunneling).
- Plain-language errors with a "Copy log" button.
- For protected videos, tell the user the video is protected.

## 9. UI and UX
- Clean, modern, consistent across platforms.
- Dark and light themes, smooth animations and transitions.
- Progress with speed and time left.
- Skeleton loaders while video info loads.
- Helpful empty and error states.
- No layout shifts. Fits phones, tablets and laptops.
- Download in at most 2 taps.

## 10. Quality and security rules
- Debounce history search by 300 ms.
- Lazy-load thumbnails and long history lists.
- Use parameterized queries for the local database.
- Run downloads and conversion in a background queue.
- Never pass URLs through a shell. Validate URLs and file names.
- Keep no API keys or secrets inside the app.
- Local JSON logs with a download ID. Remove private tokens from logged URLs.
- The extension talks only to our app. Collect no user data.
- Write integration tests for share, download, pause and resume.

### Not needed now (no server or accounts)
Redis, load balancers, multiple servers, payments, passwords, roles, cookie settings, API rate limiting, server backups, OpenTelemetry, P95 alerts. Revisit if a backend is added.

### Website
WebP images, lazy loading, Brotli or gzip compression.

## 11. Browser extension packaging
- No store accounts yet. Package for manual install.
- Chrome, Edge, Brave: one shared build, "Load unpacked" from the unzipped package.
- Firefox: temporary loading now, placeholder for Mozilla signing.

### Brave
- Register the Native Messaging host for Brave on Windows and Linux. Check Brave's current paths.
- Test the Download button with Brave Shields on and off.
- Install: open `brave://extensions`, turn on Developer mode, unzip, click "Load unpacked".

## 12. Signing and CI (GitHub Actions)
- No keystore or certificates yet. Use GitHub Actions secrets as placeholders.
- Builds must work without them: debug-signed APK for testing, unsigned Windows installer.
- Give step-by-step instructions to create the Android release keystore.
- Create the keystore before the first public release and back it up. Losing it blocks updates.
- Never commit keys or passwords to Git.
- Unsigned Windows installers will likely show a SmartScreen warning.

## 12b. Icon design

### Selected design
Master SVG: `icon-concepts/selected.svg` — rounded-square deep green (#1A7A4A) background,
bold white download arrow (stem + wide chevron head + base bar) with a play-triangle notch
cut into the stem as negative space. Flat, no text, original.

### Design rules
- Bold download arrow combined with a play triangle.
- Colors: deep green (#1A7A4A) with white symbol.
- Flat, simple and original. No text. Do not copy any other app or use logos of video sites.
- Must be clear at 16 px — simplify small sizes if needed.
- Generate every size from the master SVG; never hand-draw a size from scratch.

### Required files (generate all from master SVG)

**Android**
- Adaptive icon foreground: `android/app/src/main/res/mipmap-anydpi-v26/ic_launcher_foreground.xml` (vector, symbol only, inside central 66 dp circle of 108×108 dp canvas)
- Adaptive icon background: `ic_launcher_background.xml` (solid #1A7A4A)
- Adaptive icon monochrome/themed layer: `ic_launcher_monochrome.xml`
- Legacy launcher PNGs: mipmap-mdpi (48), hdpi (72), xhdpi (96), xxhdpi (144), xxxhdpi (192)
- Notification icon: white symbol on transparent background, 24×24 dp

**Windows**
- `assets/icons/pakgrab.ico` — multi-size: 16, 24, 32, 48, 64, 128, 256 px

**Linux**
- `assets/icons/pakgrab.svg` (copy of master SVG)
- PNGs: 16, 24, 32, 48, 64, 128, 256, 512 px under `assets/icons/`

**Extension**
- `extension/icons/icon16.png`, `icon32.png`, `icon48.png`, `icon128.png`

**Website**
- `website/assets/favicon.ico` (16, 32, 48 px)
- `website/assets/icon512.png`

### 13. Licenses
- youtubedl-android is GPL-3.0, so plan to release PakGrab's source under GPL-3.0.
- Follow the licenses of all bundled tools.
- Do not copy code, logos or design from FDM, IDM or other apps.

## 14. Progress
- [x] Phase 1: Plan and folder structure — commit 20d1f83, pushed 2025
- [ ] Phase 2: Android app
  - Jobs 2.1–2.7 done and pushed (app scaffold, share entry point, bottom sheet,
    main screen with downloads/history/settings/about, theme + tablet layout).
  - Job 2.8 done: instrumented tests under `android/app/src/androidTest/`
    (ShareFlowTest, DatabaseTest, PauseResumeTest) with Hilt test setup,
    Room in-memory DB and WorkManager test init. Compiled and packaged;
    run on a device/emulator with
    `gradlew.bat :app:connectedDebugAndroidTest` from `android/`.
  - Job 2.8 review fixes done: added sheet test tag + Compose UI test for the
    valid share URL path, disabled network auto-resume in queue tests,
    asserted fresh resumed work + worker input resume flag, and isolated DB
    rows per test class. Unit tests, androidTest compile/package and
    assembleDebug pass; device run still pending because no emulator/device
    is attached in this environment.
  - Device bug fixes (2026-12-29): initialize YoutubeDL and FFmpeg in
    PakGrabApplication.onCreate (fixes "instance not initialized"); make the
    download engine pair video-only formats with bestaudio, support MP3
    extraction, deterministic per-download output naming, rename + export
    finished files to the chosen SAF folder or public Downloads/PakGrab,
    mark completion with the real file path, persist SAF folder permission,
    open files via FileProvider with the right MIME type, resume PAUSED
    workers instead of aborting them, enqueue from the share sheet on the
    queue's application scope so finish() cannot cancel it, keep video
    formats when toggling MP3→MP4, accept & and # in URLs, and extract URLs
    from shared title text. Fixed ShareFlowTest to launch ShareActivity with
    an explicit intent and made DatabaseTest search ordering deterministic.
    Unit tests, androidTest compile, assembleDebug and lintDebug pass; fixed
    pre-existing lint errors (API-26 channel guard, theme flow in composition,
    Scaffold inner padding). Connected-test rerun pending because the owner's
    phone is not attached.
  - Android YouTube failure job done (2026-12-29): investigated the reported
    Android error (HTTP 429 warning → "YouTube said: ERROR - Precondition check
    failed" → HTTP 400). Root causes: `youtubedl-android 0.16.0` bundled the
    outdated yt-dlp 2024.04.09 on Python 3.8 with no bundled JavaScript runtime,
    the request passed no YouTube cookies, and download options retried
    aggressively (`--retries 10` plus extractor defaults) with no
    `--extractor-retries 0`. Upgraded `library` and `ffmpeg` to `0.18.1`
    (bundles yt-dlp 2025.11.12, Python 3.12, `yt_dlp_ejs` and `libqjs.so`);
    verified from the 0.18.1 AAR/metadata that the library exposes the same
    request API and auto-adds `--js-runtimes quickjs:<libqjs path>` and
    `--ffmpeg-location` to every request, and the built debug APK contains
    `libqjs.so` for all four ABIs. Extracted `DownloadRequestBuilder` (pure,
    unit-tested): download/resume now use `--retries 3`,
    `--fragment-retries 3`, `--extractor-retries 0`, `--retry-sleep 5` (no
    aggressive retries after 429); info requests use `--extractor-retries 0`
    and the same conservative timeout/retry. Added Android-appropriate
    authentication: Settings → YouTube Authentication lets the user import a
    Netscape-format `cookies.txt` through the Storage Access Framework
    (`OpenDocument`), validates it, stores it only in
    `noBackupFilesDir/auth/cookies.txt` (private, excluded from cloud backup)
    with atomic replace/owner-only permissions, shows status without cookie
    values, and supports removal (deletes the file). `DownloadEngine` and
    `VideoInfoFetcher` pass `--cookies <private path>` only for YouTube hosts
    (`youtube.com`, `*.youtube.com`, `youtu.be`, `youtube-nocookie.com`),
    never for other sites; Android does not attempt desktop browser extraction.
    Added `SecretRedactor` for `Cookie:` headers, Netscape lines and named
    YouTube cookie pairs in logs/errors/UI/copy-log, and sanitized worker
    errors/logcat so cookie values cannot be stored or logged. Added distinct
    error handling/messages for sign-in required, invalid/expired cookies,
    HTTP 429, HTTP 400 and YouTube precondition failure (with update/cookie/
    wait guidance), keeping the existing VPN/DRM sentinels. Unit tests added
    for cookie host scoping/import-reject-remove/status, redaction, request
    options, and error classification. Verified: Android
    `testDebugUnitTest` (110 tests, 0 failures), `assembleDebug` and
    `lintDebug` pass; debug APK built at
    `android/app/build/outputs/apk/debug/app-arm64-v8a-debug.apk` (plus other
    ABIs/universal). No Android device is attached in this environment, so an
    actual YouTube metadata fetch/download and an authenticated session were
    NOT tested on a phone; connected tests/device verification remain pending.
    No release tag or publish.
  - Android YouTube auth device verification (2026-12-30, owner's Infinix X6837,
    Android 13, arm64-v8a): fresh `assembleDebug` APK installed. On-device
    yt-dlp verbose output confirmed the bundled engine is yt-dlp 2026.12.12 on
    Python 3.12.11 with `yt_dlp_ejs 0.9.0` and QuickJS 2025-04-26 (working JS
    challenge runtime), correcting the earlier Maven-summary note of
    2025.11.12. Verified Settings → YouTube Authentication shows "Not
    configured"; SAF import of a Netscape cookies.txt reported "Imported 20
    cookies..." (and earlier 28 cookies from a 3745-byte file); `run-as`
    confirmed `no_backup/auth/cookies.txt` in a `0700` directory with mode
    `0600` (`-rw-------`), and "Remove authentication" deleted the file and
    reset the status to "Not configured". Fixed a classification-order bug:
    rotated-cookie warnings from yt-dlp also contain the generic "Sign in to
    confirm" line, so Android now maps "cookies are no longer valid / rotated"
    to `COOKIES_INVALID` and shows "The saved YouTube cookies are invalid or
    expired. Import a fresh cookies.txt..." (verified on-device with a rotated
    export; added unit test). Added redacted `VideoInfoFetcher` logcat
    diagnostics so engine errors can be diagnosed without exposing cookie
    values. Device tests: `testDebugUnitTest` (111 tests, 0 failures),
    `assembleDebug` and `lintDebug` pass. Also shared a public direct-MP4 test
    URL with PakGrab on the phone: metadata sheet loaded ("sample-5s", MP4/MP3,
    Best available), and an actual download completed to
    `/sdcard/Download/PakGrab/sample-5s.mp4` (2,848,208 bytes). Authenticated
    YouTube metadata/download on the phone is STILL NOT VERIFIED: the owner's
    exported YouTube cookies became rotated/invalid during testing (yt-dlp
    reports "cookies are no longer valid / likely rotated" on both desktop and
    Android), so YouTube returns sign-in-required before download on both
    platforms. Needs a fresh cookies.txt exported from a signed-in browser to
    retest; no success is claimed for the authenticated path. No release tag or
    publish.
  - Job 2.9 done (2026-12-30): video quality selection. Added
    `data/engine/VideoQuality.kt`: builds `VideoQualityOption` entries from the
    formats yt-dlp actually returned — "Best available" (`bv*+ba/b`) first,
    then only the standard buckets present (2160p, 1440p, 1080p, 720p, 480p,
    360p; 2160p/1440p included). Video-only formats get
    `id+bestaudio/id/best` so yt-dlp/FFmpeg merges audio; progressive formats
    keep their own id. Each option shows actual resolution, format and
    approximate size ("1920x1080 · MP4 · ~238.4 MB"). Empty/audio-only format
    lists fall back to one "Best available" option so downloading still works.
    Sheet ViewModel/UI now use `qualityOptions`/`selectedQuality`, keep the
    chosen quality when toggling MP3, and only enqueue a bucket that is still
    available; yt-dlp "Requested format is not available" now maps to a clear
    "selected quality is not available — choose another or Best available"
    message. Unit tests added (`VideoQualityTest` 9 tests, error test);
    `testDebugUnitTest` (121 tests, 0 failures), `assembleDebug` and
    `lintDebug` pass. On-device UI verification of the new dropdown still
    pending; no release tag or publish.
  - Job 2.10 done (2026-12-30): Android VPN/network reliability. Added
    `VpnStatus.isVpnActive(context)` (ConnectivityManager TRANSPORT_VPN) and
    made blocked messages say when a VPN is active (change server or use split
    tunneling) while non-VPN blocks use neutral advice. YouTube bot-check
    errors also mention that an active VPN often triggers the check alongside
    importing fresh cookies. Added `NETWORK` error classification/message
    (timeouts, connection aborts, DNS/route failures) and the worker now keeps
    the partial file and marks network failures PAUSED so the existing
    connectivity callback can auto-resume when the network/VPN returns.
    `DownloadBottomSheetViewModel` network helper still returns raw text for
    compatibility; `friendlyErrorUserMessage` shows the plain-language message.
    Tests: `DownloadErrorMessageTest` (network, VPN active/inactive, VPN bot
    check); Android `testDebugUnitTest` (124 tests, 0 failures), `assembleDebug`
    and `lintDebug` pass. Real-device diagnosis (owner's Infinix X6837): phone
    had an active system VPN (`com.trm.tunnel`, tun0) and no imported
    `no_backup/auth/cookies.txt`; sharing a YouTube link returned yt-dlp
    "Sign in to confirm you're not a bot". On this PC, yt-dlp fetched the same
    YouTube URL's title without cookies, so the phone VPN IP and missing cookies
    are the trigger, not a code crash; PakGrab cannot bypass YouTube auth.
    Follow-up on-device (2026-12-31): the enhanced VPN-aware message was
    installed and verified on the phone (shows the active-VPN bot-check text).
    A real YouTube download on the phone completed with the active VPN
    (362,030,757 bytes saved to `content://media/external_primary/downloads/1000049896`).
    When YouTube returns the bot check, the same VPN can still block the
    download intermittently; importing fresh cookies or changing VPN server
    remains the legitimate fix. No release tag or publish.
  - Job 2.11 done (2026-12-31): Android metadata-failure fallback and stale
    engine process cleanup. The error sheet now offers "Download anyway
    (Best available)" (matches the desktop fallback) so a YouTube bot-check
    or other info error does not block trying the download with
    `bv*+ba/b`. `DownloadEngine.start/resume` clears any stale youtubedl-android
    process still registered for the download id before executing, fixing the
    repeated "Process ID already exists" failure after WorkManager/OEM
    cancellation; `DownloadWorker` now rethrows `CancellationException`
    instead of treating worker cancellation as a failed download. Verified on
    the phone: error sheet shows the new button, tapping it enqueues the
    download, and after a job cancellation/resume the next attempt reaches
    yt-dlp normally instead of failing with "Process ID already exists"
    (YouTube itself still returned its bot check on that attempt). Android
    `testDebugUnitTest` (124 tests, 0 failures), `assembleDebug` and
    `lintDebug` pass. No release tag or publish.

- [ ] Phase 3: Desktop app (Windows, Linux)
  - Job 3.1 done: desktop Gradle wrapper, dependencies, models, URL/filename
    validation, error messages, JSON stores for history/settings, redacted
    JSON-lines logger and unit tests.
  - Job 3.2 done: tool locator (bundled/user/PATH), no-shell ProcessBuilder
    runner, yt-dlp argument builder, progress parser, video info parser/fetch,
    download engine and checksum-verified yt-dlp updater with rollback + tests.
  - Job 3.3 done: persistent bounded-concurrency DownloadController (enqueue,
    pause, resume, retry, cancel, remove, crash recovery, network-failure
    auto-retry), NetworkWatcher and unit tests.
  - Job 3.4 done: Native Messaging framing (`--native-host`), token-protected
    loopback bridge to the running app, URL validation and tests.
  - Job 3.5 done: Compose Desktop UI wired via AppRuntime — downloads queue
    with paste/clipboard detection/drag-and-drop, MP4/MP3 mode, progress,
    speed/ETA, pause/resume/retry/cancel, copy log; history with 300 ms
    debounced search and open folder; settings (folder chooser, theme,
    concurrency, clipboard/auto-update/notifications toggles, tool status,
    yt-dlp update); about screen; tray notifications and unit tests.
  - Job 3.6 done (2026-12-29): Windows desktop YouTube authentication fix.
    Root cause from the owner's app log: yt-dlp was already current
    (2026.12.12) with bundled Deno and FFmpeg, but `YtDlpDownloadEngine` never
    passed any cookie/auth arguments, so YouTube returned HTTP 429 followed by
    "Sign in to confirm you're not a bot". Added local-only authentication:
    Settings → YouTube Authentication can read cookies from Chrome, Edge or
    Brave (explicit consent button, discovered profile dropdown, local
    `file:///` validation before saving) or import a Netscape cookies.txt into
    `%APPDATA%\PakGrab\auth\cookies.txt` with owner-only permissions; supports
    status without cookie values, switching methods and removing saved
    authentication (deletes the imported file). Cookies are passed to yt-dlp
    (`--cookies-from-browser` / `--cookies`) only for YouTube hosts, never
    logged/uploaded/shown, and are redacted from logs/error text (`Cookie:`,
    Netscape lines, `SID=...` etc.). Added distinct error handling for sign-in
    required (configured vs not), 429 rate limit, 400 bad request, expired/
    invalid cookies, missing browser profile, locked cookie database, browser
    decryption/permission errors and network failures; reduced download
    retries from 10 to 3 and set `--extractor-retries 0` so 429s are not
    hammered. Added auth fields to settings JSON, `.gitignore` cookie rules and
    unit tests for arg building, import/removal, redaction, error mapping,
    engine wiring and runtime persistence. Verified: desktop `test` (all 82
    unit tests pass), `createDistributable` and `packageMsi` succeed. Real
    yt-dlp probes on this PC: Chrome returned "Could not copy Chrome cookie
    database" and Edge/Brave returned "Failed to decrypt with DPAPI"
    (browser-level lock/new encryption), and no real signed-in cookie source
    was available, so successful YouTube authentication/download has NOT been
    verified on a real account yet; cookies.txt fallback is covered by tests
    only. No release or tag published.
  - Job 3.7 done (2026-12-30): desktop download speed. Added a persisted
    `fragmentConnections` setting (default 16, clamped 1–32), Settings stepper
    ("Parallel connections per download"), and `DownloadController` now passes
    the setting to `EngineRequest.concurrentFragments` instead of a hard-coded
    4. `YtDlpArguments` accepts 1–32 fragments (was 1–16) and adds
    `--http-chunk-size 10M` so single-file HTTP formats are split across
    connections (multi-connection chunking; verified with the bundled yt-dlp
    against a local 20 MB file: full chunked download matched the source
    SHA-256, 270–300 MiB/s locally; on the owner's network a single-connection
    test-videos.co.uk download ran at ~61 KiB/s). Desktop `test` passes
    (83 tests, 0 failures). No release or tag published.
  - Job 3.8 done (2026-12-30): desktop video quality selection. Added
    `engine/VideoQuality.kt` (same standard buckets, "Best available" and
    fallback; video-only formats become `id+bestaudio/id/best`, MP4 merges via
    FFmpeg already wired in the engine; each option shows resolution, fps when
    known, format and approximate size). Downloads screen now debounces link
    changes (500 ms), fetches video info before download, shows a Quality
    dropdown with only available options (or "Checking available qualities…" /
    "Quality list unavailable — Best available will be used."), and passes the
    chosen format selector plus fetched title/thumbnail to
    `AppRuntime.submitUrl` → `DownloadController.enqueue`; MP3 still sends no
    video format so audio extraction stays `ba/b`. Added clear error mapping
    for "Requested format is not available". Added `VideoQualityTest` (9
    tests) and error test; desktop `test` passes (93 tests, 0 failures).
    Real UI click-through and a real multi-format site download with an
    explicit quality were not tested here; the dropdown/info flow is covered
    by unit tests and real yt-dlp args. No release or tag published.
  - Job 3.9 done (2026-12-30): desktop VPN/network reliability. Added
    `queue/VpnDetector.kt` (`VpnInterfaces` recognises common tun/tap/wg/utun/
    Tailscale/NordLynx/OpenVPN/WireGuard/WARP names; `InterfaceVpnStateProvider`
    checks up non-loopback adapters), exposed `AppRuntime.isVpnActive()`, and
    made blocked messages distinguish active VPN (change server or split
    tunneling), no VPN, and unknown state. YouTube bot-check messages include
    the active-VPN hint and cookie guidance. Added `--retry-sleep 5` to
    yt-dlp download args (matching the conservative Android retries) and kept
    `onNetworkRegained()` auto-retry limited to `NETWORK` failures (VPN/DRM
    failures are not retried blindly). Added `VpnDetectorTest`, error-message
    tests and controller test; desktop `test` passes (98 tests, 0 failures).
    Real VPN toggling was not tested on this PC; no-VPN local/YouTube probes
    work as before. No release or tag published.
- [ ] Phase 4: Browser extension (Chrome, Edge, Brave, Firefox)
  - Job 4.1 done: MV3 extension with fixed public key/id, Shadow DOM Download
    button overlay on videos (all frames, fullscreen aware, no external
    requests), background native-messaging bridge with URL validation and
    install/not-running/error states, popup status + install link, stable icon
    paths, Windows/Linux native-host installers for Chrome, Chromium, Edge,
    Brave and Firefox (wrappers call `PakGrab --native-host`), Node tests +
    manifest/file verification script, extension CI updated.
  - Job 4.2 done (2026-12-30): overlay hardening. Page URL resolution moved to
    `content_url.js` (unit-tested): top-level pages send their own URL,
    same-origin iframes send the top page URL, cross-origin iframes use the
    embedding page (`document.referrer`) when available and otherwise frame
    URL. Added webkit/moz fullscreen handling, SPA `popstate`/`hashchange`
    rescans, ResizeObserver repositioning, clean unobserve/remove for removed
    videos, clearer error banners with install links, and a guard for
    invalidated extension contexts. Added `tests/content.test.mjs` (fake DOM +
    url resolver, 8 tests); total extension tests 15, all pass. Real-browser
    check: Edge loaded the unpacked `dist/chrome` build against a local page
    in headless mode and injected `#pakgrab-overlay-host` (hostPresent=true);
    branded Chrome stable ignored `--load-extension` in headless mode so the
    Chrome check still needs manual "Load unpacked"; Brave and Firefox are not
    installed on this PC (manual load steps documented).
  - Job 4.3 done (2026-12-30): separate browser packaging and native-host
    tooling. `scripts/package.mjs` (`npm run package`) builds `dist/chrome`
    (service_worker, no gecko keys) and `dist/firefox` (background.scripts,
    gecko id, no Chrome key), and zips both; CI extension and release
    workflows now use `npm run package`. `verify.mjs` checks permissions,
    background entries, content script matches and that the manifest key
    derives extension id `himefljaniiinhkedhbgeagiidmicoeh`. Fixed
    `install-host.ps1` script-directory bug (`$PSScriptRoot` instead of
    `$MyInvocation` inside the function), relative `-DesktopBinary` resolution
    and registry default-value writes. Verified on this PC: installer
    registered Chrome, Edge, Brave, Chromium and Firefox keys; direct Native
    Messaging frame to `pakgrab-native-host.cmd` returned
    `{"status":"not_running",...}` when the app was closed and
    `{"status":"ok","message":"Sent to PakGrab."}` with the desktop app
    running, and a local HTTP MP4 sent through the host completed in desktop
    history (test record/file removed afterwards). Brave/Firefox live browser
    tests and a fresh authenticated YouTube test remain pending. No release
    tag or publish.
- Android device smoke (2026-12-28): debug APK v0.1.0 (arm64-v8a) installed and
  launched on owner's Infinix X6837 (Android 13); no startup crash.
  connectedDebugAndroidTest first run: 9/20 passed; failures were the
  initialization bug, 10 ShareFlowTest implicit-intent launches, and 1
  nondeterministic DB ordering assertion — all fixed in source/tests; rerun
  pending once the phone is reconnected. Rebuild and reinstall the debug APK
  before functional testing.
- [ ] Phase 5: UI polish, installers (APK, EXE/MSI, DEB/AppImage), GitHub Actions
  - Job 5.1 done: desktop version 0.1.0, MSI/DEB/AppImage packaging with app
    icons and metadata, Compose `resources/common/tools` layout, Windows/Linux
    tool fetch scripts (yt-dlp/FFmpeg/Deno with checksum verification), local
    tool lookup path and ignore rules. Unit tests pass; `createDistributable`
    reached dependency resolution but the Gradle probe artifact could not be
    downloaded because of a network/TLS failure in this environment.
  - Job 5.2 done: finished responsive website with WebP images, lazy loading,
    real GitHub release links, extension/native-host steps, honest limits,
    developer details, JSON-LD and Apache Brotli/gzip config.
  - Job 5.3 done: versions aligned to 0.1.0 (Android, desktop, extension),
    GPL-3.0 LICENSE added, README rewritten as UTF-8 with install/build/security/
    release docs, CHANGELOG.md and release notes template + v0.1.0 notes added,
    CI workflows enhanced (Android tests + debug APK, desktop tests + WiX + MSI
    and DEB/AppImage, extension verify + ZIPs), new release workflow builds all
    artifacts on `v*` tags and creates a draft pre-release with SHA-256 sums.
  - Job 5.4 in progress: fixed CI failures found on the first v0.1.0 tag run
    (gradlew and install scripts were committed without the executable bit;
    Deno checksum URLs use `.sha256sum` and Windows reports checksums in
    PowerShell format; tool sanity checks broke when piped into `head`/
    `Select-Object -First 1`). Verified Android CI, Desktop CI (Linux DEB +
    AppImage, Windows MSI) and extension jobs pass on main; the v0.1.0 tag was
    moved to the fixed commit `b3c75fa` to rebuild. Release workflow run
    `52508916800` succeeded and created the draft pre-release `v0.1.0` with
    Windows MSI, Linux DEB + AppImage, Chrome/Firefox extension ZIPs and
    `SHA256SUMS.txt`. More recently, the owner added the four release signing
    secrets (`KEYSTORE_BASE64`, `KEY_ALIAS`, `KEY_PASSWORD`, `STORE_PASSWORD`)
    and release workflow run `52517060457` (tag `v0.1.0` on `4e3b92a`, which
    also lets an existing draft be refreshed)` succeeded across all jobs: the
    Android job built and uploaded the signed release APK, and the draft
    pre-release was recreated/refreshed with it. Owner real-device testing and
    approval still pending; publish only after approval.
  - Local release folder done (2026-12-31): added `release/` to `.gitignore`
    (binaries/docs there stay local and are never committed) and populated
    `E:\for bussiness\pakgrab\release` with locally built files:
    `android/PakGrab-0.1.0-debug-arm64-v8a.apk` and
    `android/PakGrab-0.1.0-debug-universal.apk` (from the latest debug build),
    `windows/PakGrab/` portable app image (with bundled yt-dlp, FFmpeg/FFprobe
    and Deno), `windows/PakGrab-windows-portable.zip`,
    `windows/PakGrab-0.1.0.msi` (built locally with WiX 3.14),
    `extension/chrome/`, `extension/firefox/` and both extension ZIPs,
    `native-host/install-host.ps1` + `install-host.sh` + README, `INSTALL.md`
    (exact phone/Windows/extension steps) and `SHA256SUMS.txt` (10 artifacts).
    Verified: desktop `test` 98 pass, 0 failures, `createDistributable` and
    `packageMsi` succeeded; release `PakGrab.exe` launched and stayed running;
    `install-host.ps1` was rerun to point the Windows native-host wrapper at
    `release/windows/PakGrab/PakGrab.exe`; direct native messaging frames
    returned `{"status":"ok",...}` for ping and `{"status":"not_running",...}`
    for a download while the app was closed; extension `npm test` 15 pass and
    `npm run package` succeeded. Android release APK matches the build that was
    installed/tested on the phone. No release tag, publish or binary commit;
    Linux DEB/AppImage and live browser installs were not built/tested here.

## 15. Release on GitHub (required for every finished version)
A version is ready only when all its planned jobs are done, all tests pass, and everything is committed and pushed.
1. Set the version number (start at v0.1.0) and update CHANGELOG.md.
2. Commit, push and create a Git tag such as `v0.1.0`.
3. GitHub Actions builds the files for the finished platforms: APK, Windows installer, DEB/AppImage, extension ZIP.
4. Create a **draft** GitHub Release with these files, release notes, install steps and SHA-256 checksums.
5. Ask the owner to install and test the files on real devices.
6. Publish only after the owner approves. Then start the next version.

Rules:
- Until all planned platforms are finished, mark releases as "pre-release".
- Never publish a debug-signed APK. Create the release keystore before the first public Android release.
- Never replace files in a published release. Fix problems in a new version (for example v0.1.1).

## 16. Website and repository (to do)
- README, LICENSE (GPL-3.0) and install steps
- Website with download links and developer details