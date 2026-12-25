#!/bin/sh
# Builds and installs the video test app. See README.md next to this file.
#   scripts/dev/video-test/install.sh SERIAL...
set -eu
HERE=$(cd "$(dirname "$0")" && pwd)
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
ADB="$ANDROID_HOME/platform-tools/adb"
[ -n "${1:-}" ] || { echo "Which device?"; "$ADB" devices -l; exit 1; }
"$HERE/../../../gradlew" -p "$HERE" assembleDebug
for DEVICE in "$@"; do
  echo "Installing on $("$ADB" -s "$DEVICE" shell getprop ro.product.model)"
  "$ADB" -s "$DEVICE" install -r "$HERE/build/outputs/apk/debug/VideoTest-debug.apk"
done
