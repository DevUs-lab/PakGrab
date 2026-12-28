# Bundled tools

Place `yt-dlp`, `ffmpeg`/`ffprobe` and `deno` binaries for the target platform in
this folder before packaging (or let CI download them into it).

- Windows: `yt-dlp.exe`, `ffmpeg.exe`, `ffprobe.exe`, `deno.exe`
- Linux: `yt-dlp`, `ffmpeg`, `ffprobe`, `deno`

The app also looks in `%APPDATA%/PakGrab/tools` (Windows) or
`~/.config/pakgrab/tools` (Linux), where a verified yt-dlp update is stored,
and finally in the system `PATH`.
