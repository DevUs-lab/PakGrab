# Changelog

All notable changes to PakGrab are documented here. The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and versions use [Semantic Versioning](https://semver.org/).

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
