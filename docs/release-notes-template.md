# PakGrab vX.Y.Z

> This version is a **pre-release**. The builds are attached for testing; they are not yet published for general use.

## What's new

- Item one
- Item two

Full history: [CHANGELOG.md](../CHANGELOG.md)

## Downloads

| Platform | File | Notes |
|---|---|---|
| Android 7+ | `PakGrab-vX.Y.Z-android-universal.apk` | Signed release APK. Install via “Install unknown apps”; never share a debug build. |
| Windows 10/11 x64 | `PakGrab-X.Y.Z.msi` | Unsigned; SmartScreen → **More info → Run anyway**. Bundles yt-dlp, FFmpeg and Deno. |
| Linux | `PakGrab_X.Y.Z_amd64.deb`, `PakGrab-X.Y.Z-x86_64.AppImage` | Bundles yt-dlp, FFmpeg and Deno. AppImage may need `libfuse2`. |
| Browsers | `pakgrab-extension-chrome.zip`, `pakgrab-extension-firefox.zip` | Load unpacked / temporary add-on. Requires the desktop app and native host installer. |
| Checksums | `SHA256SUMS.txt` | Verify downloads with `sha256sum -c SHA256SUMS.txt`. |

## Install steps

1. **Android:** download the APK, allow “Install unknown apps” for your browser/file manager, open the APK and install. Share a video link to PakGrab or paste it on the main screen.
2. **Windows:** run the MSI. If SmartScreen appears choose **More info → Run anyway**. Paste/drop a link, choose MP4 or MP3, press **Download**.
3. **Linux:** `sudo apt install ./PakGrab_X.Y.Z_amd64.deb` or `chmod +x PakGrab-X.Y.Z-x86_64.AppImage && ./PakGrab-X.Y.Z-x86_64.AppImage`.
4. **Extension:** open the desktop app once, run `extension/native-messaging/install-host.ps1` (Windows) or `install-host.sh` (Linux), unzip the extension, then load it via `chrome://extensions` (Developer mode → Load unpacked) or `about:debugging#/runtime/this-firefox` → Load Temporary Add-on. Restart the browser.
5. **Checksums:** `sha256sum -c SHA256SUMS.txt` inside the downloaded folder.

## Honest limits

- DRM-protected services (Netflix, Prime Video, etc.) are not supported.
- Some sites block VPN IPs; try another VPN server or split tunneling.
- Download only content you have permission to save. Some sites, including YouTube, forbid downloading in their terms.
- Windows installers are unsigned, so SmartScreen may warn.
- Firefox extension loads temporarily until Mozilla signing is set up.

## Test checklist for the owner

- [ ] Install the Android APK and share a link to PakGrab; check MP4 and MP3, pause/resume, history, notifications.
- [ ] Install the Windows MSI on a clean PC; download an MP4 and an MP3; test pause/resume/retry, settings, history search, yt-dlp update.
- [ ] Run the Linux DEB and AppImage; repeat the desktop checks.
- [ ] Register the native host, load the extension in Chrome, Edge, Brave (Shields on/off) and Firefox; click Download over a video with the app open and closed.
- [ ] Confirm `SHA256SUMS.txt` verifies all files.

PakGrab is GPL-3.0. Developer: Umair Saeed · umairdevus@gmail.com · Pakistan.
