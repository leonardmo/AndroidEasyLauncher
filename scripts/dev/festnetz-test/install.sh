#!/bin/sh
# Builds and installs the landline test app. See README.md next to this file.
#   scripts/dev/festnetz-test/install.sh SERIAL
set -eu
HERE=$(cd "$(dirname "$0")" && pwd)
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
ADB="$ANDROID_HOME/platform-tools/adb"
[ -n "${1:-}" ] || { echo "Which device?"; "$ADB" devices -l; exit 1; }
"$HERE/../../../gradlew" -p "$HERE" assembleDebug
echo "Installing on $("$ADB" -s "$1" shell getprop ro.product.model)"
"$ADB" -s "$1" install -r "$HERE/build/outputs/apk/debug/FestnetzTest-debug.apk"
"$ADB" -s "$1" shell am start -n de.einfach.festnetztest/.MainActivity
