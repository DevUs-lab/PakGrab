# PakGrab v0.1.0

> **Pre-release.** These builds are for testing. They are not published for general use until the owner approves them.

First end-to-end PakGrab release: Android app, Windows/Linux desktop app, browser extension and website.

## What's new

- **Android:** share-to-PakGrab flow, bottom-sheet format/quality choice, background foreground-service downloads, queue with pause/resume/retry/cancel, history search, settings, dark/light theme.
- **Desktop (Windows/Linux):** paste, clipboard detection and drag-and-drop; MP4/MP3; live progress, speed and ETA; resumable persistent queue; history search; folder chooser; tray notifications; tool status and verified yt-dlp self-update with rollback; plain-language errors with redacted Copy log.
- **Browser extension:** Download button over videos (Shadow DOM, fullscreen-aware), Native Messaging bridge with URL validation to the desktop app, popup status and install link, Chrome/Edge/Brave/Firefox support and native-host installers for Windows/Linux.
- **Engine & security:** validates http/https URLs, never passes URLs through a shell, SHA-256 verification for updates, token redaction in logs, parameterized storage queries.
- **Packaging:** Windows MSI, Linux DEB and AppImage, Android APK, extension ZIPs, checksums and draft GitHub release workflow.

Full history: [CHANGELOG.md](../CHANGELOG.md)

## Downloads

| Platform | File | Notes |
|---|---|---|
| Android 7+ | `PakGrab-v0.1.0-android-universal.apk` | Signed release APK (requires signing secrets). Debug APK is for local testing only and must not be published. |
| Windows 10/11 x64 | `PakGrab-0.1.0.msi` | Unsigned; SmartScreen → **More info → Run anyway**. Bundles yt-dlp, FFmpeg, Deno. |
| Linux | `PakGrab_0.1.0_amd64.deb`, `PakGrab-0.1.0-x86_64.AppImage` | Bundles yt-dlp, FFmpeg, Deno. AppImage may need `libfuse2`. |
| Browsers | `pakgrab-extension-chrome.zip`, `pakgrab-extension-firefox.zip` | Requires the desktop app and native-host installer. |
| Checksums | `SHA256SUMS.txt` | `sha256sum -c SHA256SUMS.txt` |

## Install steps

1. **Android:** download the APK, allow “Install unknown apps” for your browser or file manager, open the APK and install. Share a video link to PakGrab or paste it on the main screen.
2. **Windows:** run the MSI. On SmartScreen choose **More info → Run anyway**. Paste or drop a link, pick MP4 or MP3, press **Download**.
3. **Linux:** `sudo apt install ./PakGrab_0.1.0_amd64.deb` or `chmod +x PakGrab-0.1.0-x86_64.AppImage && ./PakGrab-0.1.0-x86_64.AppImage`.
4. **Extension:** open the desktop app once. Run `extension/native-messaging/install-host.ps1` (Windows) or `install-host.sh` (Linux). Unzip the extension package. Load it via `chrome://extensions` (or `edge://extensions`, `brave://extensions`) → Developer mode → **Load unpacked**, or `about:debugging#/runtime/this-firefox` → **Load Temporary Add-on**. Restart the browser.
5. **Checksums:** `sha256sum -c SHA256SUMS.txt`.

## Honest limits

- DRM-protected services such as Netflix and Prime Video are not supported. PakGrab never bypasses DRM.
- Some sites block VPN IP addresses; try another VPN server or exclude PakGrab with split tunneling.
- Download only content you have permission to save. Some sites, including YouTube, forbid downloading in their terms.
- Windows installers are unsigned, so SmartScreen may warn.
- Firefox extension loads temporarily until Mozilla Add-ons signing is set up.
- Sites change often; use Settings → Tools → Update yt-dlp if a site stops working.

## Test checklist for the owner

- [ ] **Android:** install the APK (on a clean device or emulator if possible); share a link to PakGrab; test MP4 and MP3, pause/resume/retry/cancel, history search, notifications, folder selection.
- [ ] **Windows:** install the MSI on a clean Windows 10/11 PC; download an MP4 and an MP3; test pause/resume/retry, settings, history search, yt-dlp update, tray notifications.
- [ ] **Linux:** install the DEB and run the AppImage; repeat the desktop checks.
- [ ] **Extension:** run the native-host installer, then test Chrome, Edge, Brave (Shields on and off) and Firefox. Check the Download button over a video, popup status, and the install/open-app messages when the app or host is missing.
- [ ] **Checksums:** verify `SHA256SUMS.txt` matches every downloaded file.

## Build notes

- Android release APK requires GitHub Actions secrets `KEYSTORE_BASE64`, `KEY_ALIAS`, `KEY_PASSWORD`, `STORE_PASSWORD`. Without them the workflow skips the APK (never publishes a debug APK). See [keystore-setup.md](keystore-setup.md).
- Desktop installers bundle yt-dlp, FFmpeg/FFprobe and Deno, fetched during CI with SHA-256 checks for yt-dlp and Deno.
- Extension packages are built from `extension/src` for manual loading.

PakGrab is GPL-3.0. Developer: Umair Saeed · umairdevus@gmail.com · Pakistan.
