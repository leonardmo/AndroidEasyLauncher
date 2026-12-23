#!/bin/sh
# Private test devices, kept in .avd/ and never mixed up with other emulators or real devices.
#   scripts/dev/emulator.sh phone    Android 12, size of a Galaxy S10      -> emulator-5582
#   scripts/dev/emulator.sh tablet   Android 17, size of a Galaxy Tab S10  -> emulator-5580
set -eu
ROOT=$(cd "$(dirname "$0")/../.." && pwd)
SDK=${ANDROID_HOME:-$HOME/Library/Android/sdk}
export ANDROID_AVD_HOME="$ROOT/.avd" PATH="$SDK/platform-tools:$PATH"
case ${1:-} in
  phone) NAME=phone PORT=5582 API=31 TAG=google_apis W=1080 H=2280 DPI=480 START=portrait ;;
  tablet) NAME=tablet PORT=5580 API=37.0 TAG=google_apis_ps16k W=2304 H=1440 DPI=320 START=landscape ;;
  *) sed -n '2,4p' "$0"; exit 1 ;;
esac
DIR=$ANDROID_AVD_HOME/$NAME.avd
IMAGE=system-images/android-$API/$TAG/arm64-v8a/
[ -d "$SDK/$IMAGE" ] || { echo "Missing image: sdkmanager 'system-images;android-$API;$TAG;arm64-v8a'"; exit 1; }
if [ ! -d "$DIR" ]; then
  mkdir -p "$DIR"
  printf 'avd.ini.encoding=UTF-8\npath=%s\ntarget=android-%s\n' "$DIR" "$API" > "$ANDROID_AVD_HOME/$NAME.ini"
  cat > "$DIR/config.ini" <<C
AvdId=$NAME
abi.type=arm64-v8a
hw.cpu.arch=arm64
hw.cpu.ncore=4
hw.ramSize=3072
hw.lcd.width=$W
hw.lcd.height=$H
hw.lcd.density=$DPI
hw.initialOrientation=$START
hw.keyboard=yes
hw.mainKeys=no
hw.gsmModem=yes
hw.camera.back=emulated
hw.gpu.enabled=yes
hw.gpu.mode=auto
disk.dataPartition.size=4G
image.sysdir.1=$IMAGE
tag.id=$TAG
C
fi
nohup "$SDK/emulator/emulator" -avd "$NAME" -port "$PORT" -no-window -no-audio -no-boot-anim -no-snapshot \
  > "$ANDROID_AVD_HOME/$NAME.log" 2>&1 &
EMULATOR=$!
i=0
until [ "$(adb -s emulator-$PORT shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ]; do
  i=$((i + 1)); { [ $i -lt 90 ] && kill -0 $EMULATOR 2>/dev/null; } || { tail -20 "$ANDROID_AVD_HOME/$NAME.log"; exit 1; }
  sleep 2
done
echo "emulator-$PORT: Android $(adb -s emulator-$PORT shell getprop ro.build.version.release)"
