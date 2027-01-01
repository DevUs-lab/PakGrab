# Changelog

All notable changes to PakGrab are documented here. The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and versions use [Semantic Versioning](https://semver.org/).

## [Unreleased] - Plan 2 universal downloader (draft, not yet released)

Draft notes for the next pre-release. No version bump, tag or published build exists for these changes yet; see [docs/release-notes-v0.2.0.md](docs/release-notes-v0.2.0.md).

### Added

- **Desktop direct HTTP file engine:** segmented multi-connection downloads with HTTP Range requests, resumable `.pakgrab-part` and sidecar metadata, transient retries with backoff, speed throttling, `Content-Disposition` filename handling, collision-safe naming and atomic finalize. Servers without Range support fall back to a single stream.
- **Desktop File mode and routing:** new File mode in the download bar, automatic File selection for direct-file links (archives, documents, installers, disk images, audio, video, images, fonts), metadata fetch skipped for direct files, and routing between the direct engine and yt-dlp (MP4/MP3).
- **Desktop speed limit:** Settings → Speed limit (Unlimited or 256 KB/s to 10 MB/s) applies to yt-dlp (`--limit-rate`) and direct downloads.
- **Native/bridge protocol fields:** `mode` (`video`, `file`, `auto`), `referrer` and `filename` are validated; the old `{action:"download", url}` message still means video.
- **Extension browser download capture:** `downloads`, `storage` and `contextMenus` permissions; popup **Capture browser downloads** toggle (default on); browser downloads are handed to PakGrab and the browser copy is cancelled only after PakGrab accepts the download.
- **Extension right-click menus:** **Download link with PakGrab**, **Download media with PakGrab** and **Download this page with PakGrab**, registered on install and startup.
- **Android direct-file links:** shared direct file links show a **Direct file** card (URL filename, folder chip, **Download file** button), skip video metadata fetch, and enqueue with the `best` selector without MP4 merge/audio options.
- **Android chunked downloads and finalize fixes:** `--http-chunk-size 10M` is passed to yt-dlp; URL extension is used when yt-dlp reports `unknown_video` for direct files, and duplicate title extensions are stripped (`main.zip`, not `main.zip.zip`).
- **Android direct-file error handling:** network failures (connection reset/refused, DNS failures, EOF, remote disconnect, HTTP 5xx) are classified as retryable network errors and auto-resumed when connectivity returns; HTTP 403 keeps VPN-aware messaging.

### Changed

- **Android:** direct-file shares no longer run `VideoInfoFetcher`; they go straight to the download card.
- **Extension:** native messages may include optional `mode`, `referrer` and `filename`; URL validation is unchanged.

### Known limitations

- Segmented downloads need server Range support; otherwise PakGrab uses one connection.
- Browser download capture and context menus need the desktop app and native host; the browser keeps its download when PakGrab is closed or not installed.
- Android direct-file downloads use yt-dlp's generic extractor; some sites may still block them.
- Not included in this phase: site grabber, batch “download all links”, scheduler, automatic category folders, FTP/SFTP, torrents.

## [0.1.0] - 2026-12-28 (pre-release)

First end-to-end pre-release. All builds are draft/pre-release until tested on real devices.

### Added

- **Android app**: share-target link entry, bottom-sheet download choice (thumbnail, title, quality, MP4/MP3), background download service, queue with pause/resume/retry/cancel, history with 300 ms debounced search, settings (folder, theme, concurrency, notifications), about screen, light/dark theme and tablet layout, youtubedl-android engine with ABI splits.
- **Desktop app (Windows/Linux)**: Compose Multiplatform UI with paste, clipboard detection and drag-and-drop; MP4/MP3 modes; progress, speed and ETA; pause/resume/retry/cancel; persistent queue with bounded concurrency, crash recovery and network auto-retry; history with 300 ms search; settings (folder chooser, theme, concurrency, toggles, tool status, yt-dlp update); tray notifications; loopback bridge.
- **Desktop engine**: no-shell argument-based process runner, yt-dlp/FFmpeg/Deno discovery (env, app data, bundled, PATH), progress and video-info parsing, SHA-256 verified yt-dlp self-update with `.bak` rollback, plain-language errors and redacted JSON-lines logs with copy-log action.
- **Browser extension (Chrome, Edge, Brave, Firefox)**: Shadow DOM Download button overlay on web videos (all frames, fullscreen-aware, no external requests), background MV3 service worker bridging to the desktop app through Native Messaging with URL validation, popup status, install/not-running/error states, stable extension ID, Windows and Linux native-host installers for Chrome/Chromium/Edge/Brave/Firefox.
- **Packaging and CI**: Android debug APK artifact and tests; desktop MSI, DEB and AppImage packaging with bundled tool fetch scripts (yt-dlp, FFmpeg/FFprobe, Deno with checksum verification); extension ZIPs; release workflow on `v*` tags producing a draft pre-release with `SHA256SUMS.txt`.
- **Website**: responsive landing page with WebP images, lazy loading, honest limits, install and extension steps, developer details, JSON-LD and Apache Brotli/gzip config.
- **Docs**: GPL-3.0 license, README with install/build steps, keystore setup guide, native-messaging guide, release notes template.

### Known limitations

- Signed Android release APK requires repository signing secrets and a release keystore.
- Windows installers are unsigned and may trigger SmartScreen.
- Firefox extension needs temporary loading until Mozilla signing is added.
- Android instrumented tests require a real device or emulator; live extension/native-host flows require a desktop browser test.
- DRM-protected services are not supported.
