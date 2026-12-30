# PakGrab Native Messaging Host

The browser extension talks to the PakGrab desktop app through the native
messaging host `com.umairdevus.pakgrab`. The browser launches the desktop app
with `--native-host`; the app then reads length-prefixed JSON on stdin and
writes replies on stdout only. The native-host process finds the running app
through `bridge.json` in the PakGrab app-data folder and a random per-run token.

The extension ID is fixed in `extension/src/manifest.json` (public `key`):

- Chrome, Edge, Brave, Chromium: `himefljaniiinhkedhbgeagiidmicoeh`
- Firefox: `pakgrab@umairdevus.com`

## Windows (Chrome, Edge, Brave, Chromium, Firefox)

1. Build or install the desktop app (for example `cd desktop; .\gradlew.bat createDistributable`
   or run the installer).
2. Open PowerShell and run:

   ```powershell
   powershell -ExecutionPolicy Bypass -File extension\native-messaging\install-host.ps1
   ```

   If `PakGrab.exe` is somewhere else, pass it explicitly:

   ```powershell
   powershell -ExecutionPolicy Bypass -File extension\native-messaging\install-host.ps1 -DesktopBinary "C:\Path\To\PakGrab.exe"
   ```

The script writes `pakgrab-native-host.cmd` and the host manifest to
`%LOCALAPPDATA%\PakGrab\NativeMessaging\` and registers it for all five
browsers. Brave uses `HKCU:\Software\BraveSoftware\Brave-Browser\NativeMessagingHosts`.
Restart the browser after running it. The script finds the desktop app next
to an installed copy, in the local build output (`desktop\build\...`), or via
`-DesktopBinary` (relative paths are also resolved from the script folder).

## Linux (Chrome, Chromium, Edge, Brave, Firefox)

1. Build or install the desktop app (for example `cd desktop && ./gradlew createDistributable`).
2. Run:

   ```bash
   bash extension/native-messaging/install-host.sh
   # or pass the binary explicitly:
   bash extension/native-messaging/install-host.sh /path/to/PakGrab
   ```

The script writes a wrapper and manifests to `~/.config/*/NativeMessagingHosts`
(Chrome, Chromium, Edge, Brave at
`~/.config/BraveSoftware/Brave-Browser/NativeMessagingHosts`) and
`~/.mozilla/native-messaging-hosts`. Restart the browser after running it.

## Package the extension

From the `extension` folder run `npm run package` (or `npm run build`). It
verifies the source, creates two separate builds and zips them:

- `dist/chrome/` and `dist/pakgrab-extension-chrome.zip` — one shared build for
  Chrome, Edge and Brave (`background.service_worker`).
- `dist/firefox/` and `dist/pakgrab-extension-firefox.zip` — Firefox build
  using an event page (`background.scripts`) and the Firefox add-on id.

## Load the extension

- **Chrome / Edge / Brave:** open `chrome://extensions` (or `edge://extensions`,
  `brave://extensions`), enable **Developer mode**, choose **Load unpacked** and
  select the unzipped `dist/chrome` folder (or the `chrome` folder inside
  `pakgrab-extension-chrome.zip`). With Brave Shields on or off the Download
  overlay still works because the content script makes no external requests.
- **Firefox:** open `about:debugging#/runtime/this-firefox`, choose **Load
  Temporary Add-on** and select the unzipped `dist/firefox/manifest.json` (or
  `manifest.json` from `pakgrab-extension-firefox.zip`). Mozilla signing is a
  later step.

Restart the browser after running `install-host.ps1` / `install-host.sh` so
the Native Messaging host registration is picked up. If the desktop app was
installed somewhere else, pass `-DesktopBinary` (Windows) or the binary path
(Linux) to the installer.

## Test the connection

1. Open the PakGrab desktop app.
2. Open any normal web page with a video, or click the PakGrab toolbar icon.
3. Press **Download**. The app should show the new download in its queue.
4. If the app is closed, the extension shows a message to open PakGrab. If the
   native host is not installed, it shows a link to download PakGrab.
