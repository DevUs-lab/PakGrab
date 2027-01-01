# PakGrab v0.2.0 (draft)

> **Draft release notes — not released yet.** Plan 2 features are in the source tree and passing tests. No v0.2.0 tag, version bump or build has been published; creating a tag and publishing a pre-release require owner approval. The current public pre-release is v0.1.0.

Plan 2 turns PakGrab into a universal downloader: every video **and** every direct file, with IDM-style segmented downloads, browser download capture and right-click menus.

## What's new

- **Desktop File mode and direct HTTP engine:** choose **File** in the download bar, or let PakGrab auto-select it for direct links (archives, documents, installers, disk images, audio, video, images, fonts). Direct files skip metadata fetching and download through a segmented HTTP engine (up to the configured concurrent connections when the server supports Range), keep resumable `.pakgrab-part` + metadata files, retry transient failures, honor `Content-Disposition` filenames, avoid overwriting existing files and finalize atomically. Servers without Range support fall back to a single stream.
- **Desktop speed limit:** **Settings → Speed limit** caps downloads at Unlimited, 256 KB/s, 512 KB/s, 1 MB/s, 2 MB/s, 5 MB/s or 10 MB/s. Applies to yt-dlp video/audio and direct file downloads.
- **Browser extension download capture:** new popup checkbox **Capture browser downloads** (on by default). Browser downloads are sent to PakGrab with the download filename and referrer; the browser copy is cancelled and erased only after PakGrab accepts the download. If PakGrab is closed, not installed or returns an error, the browser keeps its download.
- **Browser extension right-click menus:** **Download link with PakGrab** (links, auto mode), **Download media with PakGrab** (video/audio elements, auto mode) and **Download this page with PakGrab** (page/frame, video mode). The video overlay Download button works as before.
- **Bridge protocol:** native messages now support optional `mode` (`video`, `file`, `auto`), `referrer` and `filename` with validation. Old `{ "action": "download", "url": "..." }` messages still mean video.
- **Android direct-file share links:** sharing a direct file link (for example a `.zip`, `.pdf`, `.apk` or `.png`) opens a **Direct file** card showing the filename and folder with a **Download file** button. It skips video metadata fetching and saves with the correct URL name and extension.
- **Android chunked HTTP and resume-friendly errors:** yt-dlp requests pass `--http-chunk-size 10M`; network failures (connection reset/refused, DNS errors, dropped connections, HTTP 5xx) are classified as network problems, kept retryable and re-run automatically when connectivity returns. HTTP 403 still uses the VPN-aware blocked message. Duplicate title extensions are fixed (`main.zip`, not `main.zip.zip`).

## Downloads

Expected artifact names once the owner approves and builds this version:

| Platform | File | Notes |
|---|---|---|
| Android 7+ | `PakGrab-v0.2.0-android-universal.apk` | Signed release APK (requires signing secrets). Never publish a debug build. |
| Windows 10/11 x64 | `PakGrab-0.2.0.msi` | Unsigned; SmartScreen → **More info → Run anyway**. Bundles yt-dlp, FFmpeg and Deno. |
| Linux | `PakGrab_0.2.0_amd64.deb`, `PakGrab-0.2.0-x86_64.AppImage` | Bundles yt-dlp, FFmpeg and Deno. AppImage may need `libfuse2`. |
| Browsers | `pakgrab-extension-chrome.zip`, `pakgrab-extension-firefox.zip` | Requires the desktop app and native host installer. |
| Checksums | `SHA256SUMS.txt` | Verify with `sha256sum -c SHA256SUMS.txt`. |

## Install steps

1. **Android:** download the APK, allow “Install unknown apps” for your browser/file manager, open and install. Share a video or file link to PakGrab, or paste it on the main screen.
2. **Windows:** run the MSI. If SmartScreen appears choose **More info → Run anyway**. Paste/drop a link, choose MP4, MP3 or File, press **Download**.
3. **Linux:** `sudo apt install ./PakGrab_0.2.0_amd64.deb` or `chmod +x PakGrab-0.2.0-x86_64.AppImage && ./PakGrab-0.2.0-x86_64.AppImage`.
4. **Extension:** open the desktop app once, run `extension/native-messaging/install-host.ps1` (Windows) or `install-host.sh` (Linux), unzip the extension, load it via `chrome://extensions` (Developer mode → Load unpacked) or `about:debugging#/runtime/this-firefox` → Load Temporary Add-on, then restart the browser.
5. **Checksums:** `sha256sum -c SHA256SUMS.txt` in the downloaded folder.

## Honest limits

- Segmented multi-connection downloads require the server to support HTTP Range requests; without Range support PakGrab uses one connection.
- Browser download capture and context menus require the desktop app and native host. If PakGrab is closed or the host is missing, the browser keeps its own download.
- Android direct-file downloads use yt-dlp's generic extractor; some sites may block it. The desktop direct HTTP engine handles more direct links.
- Android “network resume” re-runs the download job and produces the correct file; with chunked HTTP some servers restart from byte 0 after a failed chunk rather than continuing from the last byte.
- DRM-protected services (Netflix, Prime Video, etc.) are not supported. PakGrab never bypasses DRM.
- Some sites block VPN IPs; try another VPN server or split tunneling.
- Download only content you have permission to save. Some sites, including YouTube, forbid downloading in their terms.
- Windows installers are unsigned, so SmartScreen may warn.
- Firefox extension loads temporarily until Mozilla signing is set up.
- Not included yet: site grabber, batch “download all links”, scheduler, automatic category folders, FTP/SFTP, torrents.

## Test checklist for the owner

- [ ] **Desktop File mode:** download a large direct file with multi-connection support; pause and resume; confirm the final file matches the source, partial files are cleaned up, and no existing file is overwritten.
- [ ] **Desktop routing:** paste a direct `.zip`/`.pdf` link (File auto-selected) and a video page (MP4/MP3 unchanged); test a direct link from a site that does not support Range.
- [ ] **Desktop speed limit:** set a low limit and confirm both a video and a file stay near it; return to Unlimited.
- [ ] **Extension capture:** with the desktop app open, download a file in the browser and confirm PakGrab takes it over and the browser copy is removed; repeat with the app closed and confirm the browser download continues. Toggle capture off and confirm no handoff.
- [ ] **Extension right-click menus:** test link, media and page menus, and the video overlay button in Chrome, Edge, Brave (Shields on/off) and Firefox.
- [ ] **Android direct files:** share a direct `.zip`/`.pdf`/`.png` link; confirm the Direct file card shows the filename, download completes with the right name/extension in Downloads/PakGrab, and no metadata fetch spinner appears.
- [ ] **Android network/VPN errors:** drop the connection mid-download, restore it and confirm the download resumes automatically; test a 403 with VPN on for the VPN-aware message.
- [ ] **Packaging:** build/tag v0.2.0 only after approval and confirm `SHA256SUMS.txt` verifies all files.

## Build notes

- Android release APK needs GitHub Actions secrets `KEYSTORE_BASE64`, `KEY_ALIAS`, `KEY_PASSWORD`, `STORE_PASSWORD`. Without them the workflow skips the APK and never publishes a debug APK. See [keystore-setup.md](keystore-setup.md).
- Desktop installers bundle yt-dlp, FFmpeg/FFprobe and Deno, fetched during CI with SHA-256 checks for yt-dlp and Deno.
- Extension packages are built from `extension/src` for manual loading.
- Version strings in `android/app/build.gradle.kts`, `desktop/build.gradle.kts`, `extension/src/manifest.json`, the website and README are still v0.1.0; bump them together when the owner approves the v0.2.0 release.

PakGrab is GPL-3.0. Developer: Umair Saeed · umairdevus@gmail.com · Pakistan.
