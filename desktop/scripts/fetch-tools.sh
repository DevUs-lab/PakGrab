#!/usr/bin/env bash
# Downloads yt-dlp, FFmpeg/FFprobe and Deno for Linux into the desktop app's
# bundled tools folder before packaging. yt-dlp and Deno are verified with
# their published SHA-256 checksums; FFmpeg is checked by running it.
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
DEST="${1:-$ROOT/resources/common/tools}"
mkdir -p "$DEST"

TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

ARCH="$(uname -m)"
case "$ARCH" in
  x86_64|amd64)
    YTDLP_ASSET="yt-dlp_linux"
    FFMPEG_ASSET="ffmpeg-master-latest-linux64-gpl.tar.xz"
    DENO_ASSET="deno-x86_64-unknown-linux-gnu.zip"
    ;;
  aarch64|arm64)
    YTDLP_ASSET="yt-dlp_linux_aarch64"
    FFMPEG_ASSET="ffmpeg-master-latest-linuxarm64-gpl.tar.xz"
    DENO_ASSET="deno-aarch64-unknown-linux-gnu.zip"
    ;;
  *)
    echo "Unsupported architecture: $ARCH" >&2
    exit 1
    ;;
esac

echo "Downloading tools for Linux ($ARCH) into $DEST"

# --- yt-dlp ---------------------------------------------------------------
curl -fsSL -o "$TMP/$YTDLP_ASSET" "https://github.com/yt-dlp/yt-dlp/releases/latest/download/$YTDLP_ASSET"
curl -fsSL -o "$TMP/SHA2-256SUMS" "https://github.com/yt-dlp/yt-dlp/releases/latest/download/SHA2-256SUMS"
EXPECTED_YTDLP="$(awk -v name="$YTDLP_ASSET" '{ n=$2; sub(/^\*/, "", n); if (n == name) { print $1; exit } }' "$TMP/SHA2-256SUMS")"
if [ -z "$EXPECTED_YTDLP" ]; then
  echo "Could not find yt-dlp checksum for $YTDLP_ASSET" >&2
  exit 1
fi
ACTUAL_YTDLP="$(sha256sum "$TMP/$YTDLP_ASSET" | awk '{print $1}')"
if [ "$EXPECTED_YTDLP" != "$ACTUAL_YTDLP" ]; then
  echo "yt-dlp checksum mismatch (expected $EXPECTED_YTDLP, got $ACTUAL_YTDLP)" >&2
  exit 1
fi
install -m 0755 "$TMP/$YTDLP_ASSET" "$DEST/yt-dlp"

# --- FFmpeg / FFprobe -----------------------------------------------------
curl -fsSL -o "$TMP/ffmpeg.tar.xz" "https://github.com/BtbN/FFmpeg-Builds/releases/download/latest/$FFMPEG_ASSET"
tar -xJf "$TMP/ffmpeg.tar.xz" -C "$TMP"
FFMPEG_DIR="$(find "$TMP" -maxdepth 1 -type d -name 'ffmpeg-*' | head -n 1)"
if [ -z "$FFMPEG_DIR" ] || [ ! -f "$FFMPEG_DIR/bin/ffmpeg" ]; then
  echo "FFmpeg archive did not contain bin/ffmpeg" >&2
  exit 1
fi
install -m 0755 "$FFMPEG_DIR/bin/ffmpeg" "$DEST/ffmpeg"
install -m 0755 "$FFMPEG_DIR/bin/ffprobe" "$DEST/ffprobe"

# --- Deno -----------------------------------------------------------------
curl -fsSL -o "$TMP/deno.zip" "https://github.com/denoland/deno/releases/latest/download/$DENO_ASSET"
EXPECTED_DENO="$(curl -fsSL "https://github.com/denoland/deno/releases/latest/download/$DENO_ASSET.sha256sum" | grep -ioE '[0-9a-f]{64}' | head -n 1)"
if [ -z "$EXPECTED_DENO" ]; then
  echo "Could not fetch Deno checksum" >&2
  exit 1
fi
ACTUAL_DENO="$(sha256sum "$TMP/deno.zip" | awk '{print $1}')"
if [ "$EXPECTED_DENO" != "$ACTUAL_DENO" ]; then
  echo "Deno checksum mismatch (expected $EXPECTED_DENO, got $ACTUAL_DENO)" >&2
  exit 1
fi
unzip -q -o "$TMP/deno.zip" deno -d "$TMP"
install -m 0755 "$TMP/deno" "$DEST/deno"

# --- Sanity check ---------------------------------------------------------
"$DEST/yt-dlp" --version
"$DEST/ffmpeg" -version | head -n 1
"$DEST/deno" --version | head -n 1
echo "Tools ready in $DEST"
