#!/bin/sh
# Installs a stand-in for WhatsApp on an emulator, to test "Anrufen" and "Senden" without reaching anybody.
#   scripts/dev/fake-whatsapp/install.sh emulator-5580      watch: adb -s emulator-5580 logcat -s FakeWhatsApp
set -eu
case ${1:-} in emulator-*) ;; *) echo "Emulators only."; exit 1 ;; esac
HERE=$(cd "$(dirname "$0")" && pwd)
SDK=${ANDROID_HOME:-$HOME/Library/Android/sdk}
TOOLS=$(ls -d "$SDK"/build-tools/* | tail -1) JAR=$(ls -d "$SDK"/platforms/android-*/android.jar | tail -1)
T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
mkdir -p "$T/res/values" "$T/gen" "$T/classes"
cp "$HERE/ids.xml" "$T/res/values/"
"$TOOLS/aapt2" compile --dir "$T/res" -o "$T/res.zip"
"$TOOLS/aapt2" link -I "$JAR" --manifest "$HERE/AndroidManifest.xml" --java "$T/gen" -o "$T/app.apk" "$T/res.zip"
javac -nowarn -source 11 -target 11 -classpath "$JAR" -d "$T/classes" "$HERE/Chat.java" $(find "$T/gen" -name R.java) 2>&1 | grep -v warning || true
"$TOOLS/d8" --lib "$JAR" --min-api 31 --output "$T" $(find "$T/classes" -name '*.class')
(cd "$T" && zip -q app.apk classes.dex)
"$TOOLS/zipalign" 4 "$T/app.apk" "$T/aligned.apk"
"$TOOLS/apksigner" sign --ks "$HOME/.android/debug.keystore" --ks-pass pass:android "$T/aligned.apk"
"$SDK/platform-tools/adb" -s "$1" install -r "$T/aligned.apk"
"$SDK/platform-tools/adb" -s "$1" shell pm grant com.whatsapp android.permission.POST_NOTIFICATIONS 2>/dev/null || true # before Android 13 nobody asks
