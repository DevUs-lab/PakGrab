#!/usr/bin/env bash
# PakGrab - Native Messaging host installer for Linux
# Registers the host for Chrome, Chromium, Edge, Brave and Firefox (current user).
#
# Usage:
#   bash extension/native-messaging/install-host.sh
#   bash extension/native-messaging/install-host.sh /path/to/PakGrab
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
EXTENSION_ID="himefljaniiinhkedhbgeagiidmicoeh"
FIREFOX_ID="pakgrab@umairdevus.com"

find_binary() {
  local provided="${1:-}"
  if [ -n "$provided" ] && [ -f "$provided" ]; then
    printf '%s\n' "$provided"
    return 0
  fi
  local candidates=(
    "$REPO_ROOT/desktop/build/bin/PakGrab"
    "$REPO_ROOT/desktop/build/compose/binaries/main/app/PakGrab/bin/PakGrab"
    "$HOME/.local/bin/pakgrab"
    "/usr/bin/pakgrab"
    "/opt/pakgrab/pakgrab"
  )
  local candidate
  for candidate in "${candidates[@]}"; do
    if [ -f "$candidate" ]; then
      printf '%s\n' "$candidate"
      return 0
    fi
  done
  return 1
}

BINARY="$(find_binary "${1:-}" || true)"
if [ -z "$BINARY" ]; then
  echo "PakGrab binary not found." >&2
  echo "Build the desktop app (cd desktop && ./gradlew packageDeb or packageAppImage) or pass the path:" >&2
  echo "  bash extension/native-messaging/install-host.sh /path/to/PakGrab" >&2
  exit 1
fi
BINARY="$(cd "$(dirname "$BINARY")" && pwd)/$(basename "$BINARY")"

HOST_DIR="$HOME/.local/share/pakgrab/native-messaging"
mkdir -p "$HOST_DIR"

# Wrapper so the browser can pass its origin/--parent-window arguments safely.
WRAPPER="$HOST_DIR/pakgrab-native-host.sh"
printf -v QUOTED_BINARY '%q' "$BINARY"
cat > "$WRAPPER" <<EOF
#!/usr/bin/env bash
exec $QUOTED_BINARY --native-host "\$@"
EOF
chmod +x "$WRAPPER"

write_manifest() {
  local target="$1"
  local mode="$2"
  mkdir -p "$(dirname "$target")"
  if [ "$mode" = "firefox" ]; then
    cat > "$target" <<EOF
{
  "name": "com.umairdevus.pakgrab",
  "description": "PakGrab native messaging host",
  "path": "$WRAPPER",
  "type": "stdio",
  "allowed_extensions": [
    "$FIREFOX_ID"
  ]
}
EOF
  else
    cat > "$target" <<EOF
{
  "name": "com.umairdevus.pakgrab",
  "description": "PakGrab native messaging host",
  "path": "$WRAPPER",
  "type": "stdio",
  "allowed_origins": [
    "chrome-extension://$EXTENSION_ID/"
  ]
}
EOF
  fi
  echo "Installed native host for $mode: $target"
}

write_manifest "$HOME/.config/google-chrome/NativeMessagingHosts/com.umairdevus.pakgrab.json" "chrome"
write_manifest "$HOME/.config/chromium/NativeMessagingHosts/com.umairdevus.pakgrab.json" "chromium"
write_manifest "$HOME/.config/microsoft-edge/NativeMessagingHosts/com.umairdevus.pakgrab.json" "edge"
write_manifest "$HOME/.config/BraveSoftware/Brave-Browser/NativeMessagingHosts/com.umairdevus.pakgrab.json" "brave"
write_manifest "$HOME/.mozilla/native-messaging-hosts/com.umairdevus.pakgrab.json" "firefox"

echo ""
echo "Desktop binary: $BINARY"
echo "Wrapper:        $WRAPPER"
echo "Done. Restart your browser to apply."
