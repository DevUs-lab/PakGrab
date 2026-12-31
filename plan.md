# PakGrab: Project Plan

This is the base plan for PakGrab. `plan2.md` holds the next stage of work
(universal / IDM-style downloader). Read both before starting work.

## 0. Rules for anyone (human or AI) working on this project

- Read this file and `plan2.md` before writing code. Check the progress
  section of whichever plan you are continuing.
- Follow the work loop below for every job.
- Ask the owner if anything is unclear. Do not guess.
- Do not change a decision in this file without asking.
- Check the latest stable versions and official docs before adding a
  dependency.
- After each job, mark it done in the plan, record what was tested, commit
  and push.

### 0.1 Work loop (required)

Split work into small jobs. For each job:
1. Build only that job.
2. Test it: run the build, automated tests and lint for that component.
   Add tests for new behaviour.
3. If anything fails, fix it and rerun all tests. Never start the next job
   while a test is failing, and never delete or weaken a test to make it pass.
4. Check the diff for secrets, then commit with a clear message (one job per
   commit).
5. Push to the remote and confirm the push worked.
6. Mark the job done in the plan and continue.

Rules:
- Never commit keys, keystores, passwords, cookies or tokens.
- Never force push or rewrite history.
- Stop and ask the owner if the same failure remains after 3 attempts, the
  push fails, a decision or password is needed, or a test needs a real
  device/browser that is not available.
- At the end of each phase, report what was done, what was tested and how
  the owner can test it.
- Never tag or publish a release without the owner's approval.

## 1. Owner

- Developer: Umair Saeed
- Email: umairdevus@gmail.com
- Country: Pakistan
- Coding tool: OpenCode

## 2. Product

- Name: **PakGrab** (same in installer, taskbar, start menu and window title)
- Credit line: "PakGrab by Umair Saeed"
- Android application ID: `com.umairdevus.pakgrab`
- Type: video and file downloader
- Platforms: Android, Windows, Linux, plus a browser extension
- Distribution: website and GitHub Releases
- Name availability: not fully checked (GitHub, Play Store, domain)

## 3. Goals

- Download videos from as many sites as possible.
- On Android, share a video link to PakGrab and download it.
- Work on any internet connection, with or without a VPN.
- Very fast downloads.
- Excellent UI and UX.
- Show a Download button on top of videos in the browser.

## 4. Known limits (be honest with users)

- No app can download every video without errors.
- DRM-protected services (Netflix, Prime Video, etc.) are not supported.
  Never bypass DRM.
- Sites change often, so the download engine must be updated regularly.
- A site may block a VPN server's IP address. PakGrab can retry and advise,
  but cannot guarantee success.
- Speed also depends on the site and the user's connection.
- Users should download only what they have permission to. Some sites, such
  as YouTube, forbid downloading in their terms.

## 5. Tech stack

- Android: Kotlin, Jetpack Compose, Material 3; engine
  `io.github.junkfood02.youtubedl-android` (library + ffmpeg)
- Windows and Linux: Kotlin Compose Multiplatform desktop; bundled tools
  yt-dlp, FFmpeg and Deno (Deno is needed for YouTube)
- Extension: Manifest V3 (Chrome, Edge, Brave, Firefox)
- Website: static HTML/CSS/JS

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
- If blocked while a VPN is active, say so and suggest another VPN server or
  excluding the app (split tunneling).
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
- Not needed now (no server or accounts): Redis, load balancers, multiple
  servers, payments, passwords, roles, cookie settings, API rate limiting,
  server backups, OpenTelemetry, P95 alerts. Revisit if a backend is added.
- Website: WebP images, lazy loading, Brotli or gzip compression.

## 11. Browser extension packaging

- No store accounts yet. Package for manual install.
- Chrome, Edge, Brave: one shared build, "Load unpacked" from the unzipped
  package.
- Firefox: temporary loading now, placeholder for Mozilla signing.
- Brave: register the Native Messaging host for Brave on Windows and Linux;
  test the Download button with Brave Shields on and off; install via
  `brave://extensions` → Developer mode → Load unpacked.
- Native host installers live in `extension/native-messaging/` and whitelist
  the fixed extension id derived from the manifest key.

## 12. Signing and CI (GitHub Actions)

- Never commit the Android keystore or passwords. They live only in GitHub
  Actions secrets (`KEYSTORE_BASE64`, `KEY_ALIAS`, `KEY_PASSWORD`,
  `STORE_PASSWORD`). Back up the keystore; losing it blocks updates.
- Builds must work without secrets: debug-signed APK for testing, unsigned
  Windows installer.
- Unsigned Windows installers show a SmartScreen warning until code signing
  is added.
- Workflows:
  - `android.yml` (push/PR): unit tests, androidTest compile, debug APKs
  - `desktop.yml` (push/PR): tests, Windows MSI, Linux DEB + AppImage
  - `extension.yml` (push/PR): verify, Chrome/Firefox ZIPs
  - `release.yml` (tag `v*`): signed Android APK if secrets exist, MSI,
    DEB/AppImage, extension ZIPs, `SHA256SUMS.txt`, draft pre-release

## 13. Icon design

- Master SVG: `icon-concepts/selected.svg` — rounded-square deep green
  (#1A7A4A) background, bold white download arrow (stem + chevron head + base
  bar) with a play-triangle notch cut into the stem. Flat, no text, original.
- Rules: bold download arrow + play triangle; deep green + white; flat,
  simple, original, no text; do not copy other apps or video-site logos;
  clear at 16 px; generate every size from the master SVG (never hand-draw).
- Required outputs: Android adaptive/legacy/notification icons; Windows
  multi-size `pakgrab.ico`; Linux SVG + PNGs 16–512; extension 16/32/48/128;
  website favicon + icon512.
- Generator: `icon-concepts/generate_icons.py`.

## 14. Licenses

- youtubedl-android is GPL-3.0, so PakGrab is released under GPL-3.0.
- Follow the licenses of all bundled tools (yt-dlp, FFmpeg, Deno).
- Do not copy code, logos or design from FDM, IDM or other apps.

## 15. Current status (v0.1.0 pre-release)

- **Phase 1 — plan and structure:** done.
- **Phase 2 — Android:** app scaffold, share entry, bottom sheet, main
  screen (downloads/history/settings/about), themes, tablet layout, YouTube
  cookie import (private `no_backup/auth/cookies.txt`), yt-dlp 0.18.1 engine
  (bundled yt-dlp 2026.12.12, Python 3.12, QuickJS), quality selection,
  VPN/network error handling, metadata-failure fallback and stale-process
  cleanup are done and unit-tested. Verified on the owner's phone
  (Infinix X6837): share sheet, cookies import/remove, direct MP4 download
  and a VPN YouTube download. Not yet verified/finished: instrumented tests
  rerun on device (`./gradlew :app:connectedDebugAndroidTest`), quality
  dropdown during a real multi-format download, authenticated YouTube
  download with a fresh cookies.txt (earlier cookies rotated).
- **Phase 3 — Desktop:** engine, queue/pause/resume, native bridge, UI,
  YouTube auth (browser cookies or `cookies.txt`), concurrent connections +
  HTTP chunking, quality selection, VPN detection/messages all done with
  unit tests. Not yet verified: real UI click-through, a real multi-format
  download with explicit quality, authenticated YouTube download (no signed-in
  cookie source available on that PC), real VPN toggle test.
- **Phase 4 — Extension:** MV3 overlay button on videos, URL resolution,
  fullscreen/SPA handling, native messaging, separate Chrome/Firefox builds,
  native-host installers for Chrome/Chromium/Edge/Brave/Firefox done with
  Node tests. Verified in Edge headless and via native messaging frames;
  live Brave/Firefox checks pending (not installed on that PC).
- **Phase 5 — Packaging/release:** desktop packaging scripts, website,
  README, CHANGELOG, LICENSE, CI workflows, release workflow done. Local
  `release/` folder (git-ignored) has debug APKs, Windows portable/MSI,
  extension ZIPs, native-host scripts and checksums. Draft pre-release
  v0.1.0 exists on GitHub with signed Android APK. Owner real-device testing
  and approval pending; nothing published yet. Linux DEB/AppImage and live
  browser installs were not built/tested locally.
- **Next work:** see `plan2.md` (universal / IDM-style downloader).

## 16. Release on GitHub (required for every finished version)

A version is ready only when all planned jobs are done, all tests pass, and
everything is committed and pushed.
1. Set the version number (start at v0.1.0) and update `CHANGELOG.md` and
   `docs/release-notes-vX.Y.Z.md`.
2. Commit, push and create a Git tag such as `v0.1.0`.
3. GitHub Actions builds the files for the finished platforms.
4. Create a **draft** GitHub Release with files, release notes, install
   steps and SHA-256 checksums.
5. Ask the owner to install and test the files on real devices.
6. Publish only after the owner approves. Then start the next version.

Rules:
- Until all planned platforms are finished, mark releases as "pre-release".
- Never publish a debug-signed APK. Never replace files in a published
  release — ship a new version instead.
