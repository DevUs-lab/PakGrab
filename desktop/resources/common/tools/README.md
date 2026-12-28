# Bundled tools

Binaries in this folder are packaged into the app (Compose Desktop copies
`resources/common/*` into the app resources directory). They are not committed
to Git; download them with the fetch script before packaging:

- Windows: `powershell -ExecutionPolicy Bypass -File desktop\scripts\fetch-tools.ps1`
- Linux: `bash desktop/scripts/fetch-tools.sh`

Windows binaries: `yt-dlp.exe`, `ffmpeg.exe`, `ffprobe.exe`, `deno.exe`.
Linux binaries: `yt-dlp`, `ffmpeg`, `ffprobe`, `deno`.

At runtime the app checks, in order:

1. `PAKGRAB_TOOLS_DIR` and the app-data `tools` folder (`%APPDATA%/PakGrab/tools`
   or `~/.config/pakgrab/tools`), where a verified yt-dlp update is stored.
2. The packaged app resources `tools` folder (bundled copies from this folder).
3. The system `PATH`.

If the binaries are missing, the app still runs and can use tools from `PATH`;
the Settings -> Tools card shows which tools were found.
