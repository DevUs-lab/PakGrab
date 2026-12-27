#!/usr/bin/env bash
# PakGrab — Native Messaging host installer for Linux/macOS
# Registers the host manifest for Chrome, Edge, and Brave.
set -e

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
MANIFEST="$SCRIPT_DIR/com.umairdevus.pakgrab.json"

# Update the "path" field to point to the actual PakGrab desktop binary
# Edit the line below to match your installation path:
DESKTOP_BINARY="$SCRIPT_DIR/../../desktop/build/bin/PakGrab"
TMP=$(mktemp)
jq --arg p "$DESKTOP_BINARY" '.path = $p' "$MANIFEST" > "$TMP" && mv "$TMP" "$MANIFEST"

install_host() {
  local DIR="$1"
  mkdir -p "$DIR"
  cp "$MANIFEST" "$DIR/com.umairdevus.pakgrab.json"
  echo "Installed to $DIR"
}

# Chrome
install_host "$HOME/.config/google-chrome/NativeMessagingHosts"
# Edge
install_host "$HOME/.config/microsoft-edge/NativeMessagingHosts"
# Brave
install_host "$HOME/.config/BraveSoftware/Brave-Browser/NativeMessagingHosts"

echo "Done. Restart your browser to apply."
