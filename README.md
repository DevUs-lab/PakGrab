# PakGrab

A fast, open-source, private video and file downloader for Android, Windows and Linux, plus a browser extension.

**Developer:** Umair Saeed · **Email:** umairdevus@gmail.com · **Country:** Pakistan

PakGrab is free software under the [GPL-3.0 License](LICENSE). No accounts, no ads, no telemetry. History stays on your device.

## Components

| Component | Stack | Where |
|---|---|---|
| Android app | Kotlin, Jetpack Compose, Material 3, youtubedl-android | `android/` |
| Desktop app | Kotlin Compose Multiplatform (Windows + Linux) | `desktop/` |
| Browser extension | Manifest V3 for Chrome, Edge, Brave and Firefox | `extension/` |
| Website | Static HTML/CSS/JS | `website/` |
| Docs and release notes | Markdown | `docs/` |

## Features

- **Every file and every video:** video pages use yt-dlp (MP4/MP3 and quality selection); direct links (archives, documents, installers, disk images, audio, video, images, fonts) use the file path or the desktop direct HTTP engine.
- **Desktop File mode and direct engine:** File mode auto-selects for direct-file links; segmented Range downloads use up to the configured concurrent connections, keep resumable `.pakgrab-part` + metadata files, retry transient failures, respect `Content-Disposition` names and use atomic finalize. Server without Range support falls back to single-stream.
- **Desktop speed limit:** Settings → Speed limit (Unlimited or 256 KB/s to 10 MB/s) applies to both yt-dlp and direct file downloads.
- **Browser extension capture and menus (desktop app required):** The popup checkbox **Capture browser downloads** (on by default) hands browser downloads to PakGrab and cancels the browser copy only after PakGrab accepts it; otherwise the browser keeps the download. Right-click menus add **Download link with PakGrab**, **Download media with PakGrab** and **Download this page with PakGrab**. The video overlay Download button still works.
- **Android universal links:** Share a video or a direct file link to PakGrab; direct files show a **Direct file** card with the URL filename and skip video metadata fetch. Downloads pass `--http-chunk-size 10M`, save the URL extension/name correctly, show VPN-aware 403 messages and classify network errors as retryable so the queue resumes when connectivity returns.
- **VPN-aware behaviour:** blocked connections (including HTTP 403 with an active VPN) explain the VPN/split-tunneling option; network failures keep the download retryable; PakGrab never bypasses DRM.

The source tree includes the Plan 2 universal-downloader features listed above, planned for the next pre-release. The **current published builds are v0.1.0**; see [CHANGELOG.md](CHANGELOG.md) and the draft [Plan 2 release notes](docs/release-notes-v0.2.0.md). Version bumps, tags and new builds are made only with owner approval.

## Install (v0.1.0)

All downloads are attached to the GitHub Releases page with `SHA256SUMS.txt`. These builds are **pre-release** until the owner tests them on real devices.

### Android

1. Download `PakGrab-v0.1.0-android-universal.apk` from Releases.
2. On Android 7.0+, allow “Install unknown apps” for your browser or file manager.
3. Open the APK and install it.
4. Share a video or direct file link to PakGrab from any app, or paste a link on the main screen. Direct file links show a **Direct file** card and the **Download file** button (in source builds with Plan 2).

A signed release APK only exists when the repository signing secrets are configured (see [docs/keystore-setup.md](docs/keystore-setup.md)). **Never install or publish a debug-signed APK as a public release.**

### Windows

1. Download the MSI (or EXE) from Releases. The installer is unsigned for now, so Windows SmartScreen may warn you: choose **More info → Run anyway**.
2. Run the installer. PakGrab installs with yt-dlp, FFmpeg and Deno included.
3. Paste a link, drop it onto the window, or use the clipboard suggestion. Pick MP4, MP3 or File and press **Download**. Direct file links auto-select File (in source builds with Plan 2). Use **Settings → Speed limit** to cap download speed.

Requires Windows 10/11 x64 and a JDK-free runtime (bundled by the installer).

### Linux

- **DEB:** `sudo apt install ./PakGrab_0.1.0_amd64.deb`
- **AppImage:**
  ```bash
  chmod +x PakGrab-0.1.0-x86_64.AppImage
  ./PakGrab-0.1.0-x86_64.AppImage
  ```
AppImage may need FUSE 2 (`sudo apt install libfuse2`). Bundled tools are included in both packages.

### Browser extension

1. Install the PakGrab desktop app and open it once.
2. Register the Native Messaging host (see [extension/native-messaging/README.md](extension/native-messaging/README.md)):
   - **Windows:** `powershell -ExecutionPolicy Bypass -File extension\native-messaging\install-host.ps1`
   - **Linux:** `bash extension/native-messaging/install-host.sh`
3. Unzip `pakgrab-extension-chrome.zip` (Chrome/Edge/Brave) or `pakgrab-extension-firefox.zip` (Firefox).
4. **Chrome/Edge/Brave:** open `chrome://extensions` (or `edge://extensions`, `brave://extensions`), enable **Developer mode**, click **Load unpacked** and select the unzipped folder.
5. **Firefox:** open `about:debugging#/runtime/this-firefox`, click **Load Temporary Add-on** and select `manifest.json` inside the unzipped folder.
6. Restart the browser. Open a page with a video and click the **Download** button shown over the video, click the PakGrab toolbar icon, use the right-click menus (**Download link with PakGrab**, **Download media with PakGrab**, **Download this page with PakGrab**), or let **Capture browser downloads** (popup checkbox, on by default, in source builds with Plan 2) hand browser downloads to PakGrab. The browser keeps its copy if PakGrab is not running; the PakGrab copy replaces it only when the app accepts the download.

The extension sends only validated http/https URLs (plus an optional mode, page referrer and single-segment filename) to the desktop app through the native host. It makes no external requests from web pages and collects no data.

## Build from source

### Requirements

- JDK 17 (`JAVA_HOME` set)
- Android SDK API 35 for the Android app (e.g. `ANDROID_HOME`)
- Node.js 20+ for the extension checks/packaging
- Python 3 with Pillow only if regenerating icons

### Android

```bash
cd android
./gradlew assembleDebug
# APKs: android/app/build/outputs/apk/debug/
./gradlew testDebugUnitTest
./gradlew :app:connectedDebugAndroidTest   # needs an emulator or device
```

Release builds use [docs/keystore-setup.md](docs/keystore-setup.md).

### Desktop

```bash
cd desktop
./gradlew test                 # unit tests
./gradlew run                  # run from source
./gradlew createDistributable  # app image in build/compose/binaries/main/
```

Packaging with bundled tools:

```powershell
# Windows
powershell -ExecutionPolicy Bypass -File desktop\scripts\fetch-tools.ps1
cd desktop; .\gradlew.bat packageMsi
```

```bash
# Linux
bash desktop/scripts/fetch-tools.sh
cd desktop && ./gradlew packageDeb packageAppImage
```

The fetch scripts download yt-dlp, FFmpeg/FFprobe and Deno into `desktop/resources/common/tools/` (ignored by Git), verifying yt-dlp and Deno SHA-256 checksums. At runtime PakGrab checks `PAKGRAB_TOOLS_DIR`, the app-data `tools` folder, the bundled tools folder and then `PATH`.

### Extension

```bash
cd extension
npm run verify    # manifest, files and JS syntax
npm test          # node:test unit tests for background logic
npm run build     # zips into extension/dist/
```

### Website

The website is plain static files in `website/`. Open `website/index.html` or serve the folder with any static host. `.htaccess` enables Brotli/gzip compression and caching on Apache hosts. Images are WebP with PNG fallbacks and lazy loading where appropriate.

### Icons

All icons are generated from the master SVG `icon-concepts/selected.svg` by `icon-concepts/generate_icons.py` (Android, Windows `.ico`, Linux PNGs/SVG, extension icons, website favicon/icons). Do not hand-draw sizes.

## Security and privacy

- URLs are validated as http/https before use; URLs are never passed through a shell.
- Desktop commands use `ProcessBuilder` argument lists (no shell).
- File names and paths are validated; storage queries are parameterized.
- Logs redact tokens/query secrets and include a download ID for support; use **Copy log** in the app.
- yt-dlp self-updates are SHA-256 verified and rolled back to the previous working binary if verification or launch fails.
- No API keys or secrets live in the app.
- The extension talks only to the local PakGrab desktop app through Native Messaging.

## Known limits

- DRM-protected services (Netflix, Prime Video and similar) are not supported. PakGrab never bypasses DRM.
- Sites change often; update yt-dlp (Settings → Tools → Update yt-dlp) if a site stops working.
- Some sites block VPN IP addresses; try another VPN server or exclude PakGrab with split tunneling.
- Download speed depends on the site and your connection.
- Download only content you own or have permission to save. Some sites, including YouTube, restrict downloading in their terms.
- Windows installers are unsigned, so SmartScreen may warn until code signing is added.
- Firefox extension is loaded temporarily until Mozilla Add-ons signing is set up.
- Segmented multi-connection direct downloads require the server to support HTTP Range requests; servers without Range support use a single connection.
- Browser download capture and context menus require the desktop app and the native messaging host; if PakGrab is closed or the host is missing, the browser keeps its own download.
- Android direct-file downloads use yt-dlp's generic extractor, so a site that blocks yt-dlp also blocks that direct link; the desktop direct HTTP engine is the fallback for tough links.
- Not included yet: site grabber, batch “download all links”, scheduler, automatic category folders, FTP/SFTP, torrents.

## CI and releases

| Workflow | Trigger | Output |
|---|---|---|
| `.github/workflows/android.yml` | push/PR to `main` | Android unit tests, androidTest compile, debug APKs artifact |
| `.github/workflows/desktop.yml` | push/PR to `main` | Desktop tests, Windows MSI, Linux DEB + AppImage |
| `.github/workflows/extension.yml` | push/PR to `main` | Extension verify, Chrome/Edge/Brave and Firefox ZIPs |
| `.github/workflows/release.yml` | tag `v*` | Signed release APK (if secrets exist), MSI, DEB/AppImage, extension ZIPs, `SHA256SUMS.txt`, draft pre-release |

Release process:

1. Set the version (`android/app/build.gradle.kts`, `desktop/build.gradle.kts`, `extension/src/manifest.json`, docs/website), update `CHANGELOG.md` and add `docs/release-notes-vX.Y.Z.md`.
2. Commit and push `main`; create and push tag `vX.Y.Z`.
3. Wait for the **Release** workflow. It creates a **draft pre-release** with all artifacts and SHA-256 checksums.
4. The owner installs and tests the draft artifacts on real devices and approves publishing.
5. Publish the draft on GitHub; never replace files in a published release — ship a new version instead.

Until all planned platforms are finished, releases stay marked **pre-release**. Never publish a debug-signed APK.

## Project structure

```text
pakgrab/
├─ android/     Android app (Kotlin, Compose, Hilt, Room, WorkManager)
├─ desktop/     Compose Multiplatform desktop app
├─ extension/   MV3 browser extension + native messaging host installers
├─ website/     Static landing page
├─ docs/        Keystore guide and release notes
├─ assets/      Master icons (ICO, SVG, PNG sizes)
├─ .github/     GitHub Actions workflows
├─ plan.md      Project plan and progress
├─ plan2.md     Plan 2 universal downloader plan and progress
├─ CHANGELOG.md
└─ LICENSE      GPL-3.0
```

## License

GPL-3.0. See [LICENSE](LICENSE). PakGrab uses [yt-dlp](https://github.com/yt-dlp/yt-dlp) (Unlicense), FFmpeg (GPL/LGPL depending on build), Deno (MIT) and youtubedl-android (GPL-3.0); follow their licenses when redistributing.
