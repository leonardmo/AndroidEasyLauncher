#!/bin/sh
# Installs Einfach Start on ONE explicitly named device and grants everything it needs.
#   scripts/setup.sh <serial> [--no-lockscreen] [--teamviewer]      (serials: adb devices -l)
# Works for phone and tablet; safe to repeat after every update.
# --no-lockscreen removes the swipe/PIN screen: anyone holding the device can use it.
# --teamviewer lets TeamViewer Host connect without anybody confirming on the device.
set -eu
[ $# -ge 1 ] || { sed -n '2,6p' "$0"; exit 1; }
SERIAL=$1
OPTIONS=" $* "
APP=de.einfach.start
APK="$(cd "$(dirname "$0")/.." && pwd)/app/build/outputs/apk/debug/app-debug.apk"
on() { adb -s "$SERIAL" "$@" </dev/null; }

[ -f "$APK" ] || { echo "Build it first: ./gradlew assembleDebug"; exit 1; }
echo "Device: $(on shell getprop ro.product.manufacturer) $(on shell getprop ro.product.model)"
on install -r -g "$APK"
on shell cmd notification allow_listener $APP/$APP.NoticeService
on shell appops set $APP SYSTEM_ALERT_WINDOW allow
# Hearing aid and loudspeaker together: records the sound inside the device without asking each time.
on shell appops set $APP PROJECT_MEDIA allow
# Lets the hotspot button switch the hotspot (Android 12 to 15): Android hides that one call from normal
# apps, so exactly this class is exempted. Survives restarts, not a factory reset.
on shell appops set $APP WRITE_SETTINGS allow
# A new version without a cable (scripts/release.sh, helper settings > "Neue Version"): the app may install its own
# update, and may switch its bar on again afterwards.
on shell appops set $APP REQUEST_INSTALL_PACKAGES allow
on shell pm grant $APP android.permission.WRITE_SECURE_SETTINGS
SDK=$(on shell getprop ro.build.version.sdk | tr -d '\r')
if [ "$SDK" -le 35 ] && on shell pm list features | grep -q android.hardware.telephony; then
  OLD=$(on shell settings get global hidden_api_blacklist_exemptions | tr -d '\r')
  NEW=1
  case "$OLD" in *TetheringManager*) NEW= ;; null|"") on shell settings put global hidden_api_blacklist_exemptions Landroid/net/TetheringManager ;;
    *) on shell settings put global hidden_api_blacklist_exemptions "$OLD,Landroid/net/TetheringManager" ;; esac
  # Only a freshly started app sees it. Android switches the bar off a moment after a forced stop, hence the wait.
  if [ -n "$NEW" ]; then on shell am force-stop $APP; sleep 3; fi
fi
# Our button bar covers Android's three-button bar, so that one has to be switched on.
on shell cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.threebutton || true
# Our keyboard: large words, "Sprechen" in every app. Android's own one stays installed; back to it: Android's settings, keyboards.
on shell ime enable $APP/.TypingService >/dev/null
on shell ime set $APP/.TypingService >/dev/null
# A key of an attached keyboard that is held down repeats only after 1.5 seconds (Android: 0.4), and more slowly.
on shell settings put secure key_repeat_timeout 1500
on shell settings put secure key_repeat_delay 100
# The key with the stars on Samsung's keyboards opens no AI app. The other keys that open apps are stopped by our bar, see Keyboard.kt.
on shell settings put system ai_key_disable 1
# The bar is an accessibility service; keep any others (e.g. TeamViewer's) switched on.
BAR=$APP/$APP.BarService
CUR=$(on shell settings get secure enabled_accessibility_services | tr -d '\r')
case "$CUR" in *"$BAR"*) ;; null|"") on shell settings put secure enabled_accessibility_services $BAR ;;
  *) on shell settings put secure enabled_accessibility_services "$CUR:$BAR" ;; esac
on shell settings put secure accessibility_enabled 1
on shell dumpsys deviceidle whitelist +$APP >/dev/null
# No "swipe down to leave full screen" hint over the home screen.
on shell settings put secure immersive_mode_confirmations confirmed
# TeamViewer Host: connect without the "share screen?" question, and never put it to sleep.
if [ "${OPTIONS#* --teamviewer }" != "$OPTIONS" ] && on shell pm path com.teamviewer.host.market >/dev/null 2>&1; then
  on shell appops set com.teamviewer.host.market PROJECT_MEDIA allow
  for T in com.teamviewer.host.market com.teamviewer.quicksupport.addon.universal; do
    on shell dumpsys deviceidle whitelist +$T >/dev/null || true
    on shell appops set $T RUN_ANY_IN_BACKGROUND allow || true
  done
fi
on shell cmd role add-role-holder android.app.role.HOME $APP
if [ "${OPTIONS#* --no-lockscreen }" != "$OPTIONS" ]; then on shell locksettings set-disabled true; fi
# Straight after an update, Home may still lead to the old launcher for a moment, so try until ours is there.
# Not "am start": that would open the home page a second time, as an ordinary app.
for _ in 1 2 3 4 5; do
  on shell input keyevent HOME; sleep 1
  on shell dumpsys window | grep mCurrentFocus | grep -q "$APP/" && break
done
bar() { on shell dumpsys window windows | grep -q "Einfach Start Leiste"; }
wait_bar() { for _ in 1 2 3 4 5; do bar && return; sleep 1; done; bar; }
if ! wait_bar; then
  # An update can catch the running bar at a bad moment; Android then leaves it off until it is switched off and on.
  ALL=$(on shell settings get secure enabled_accessibility_services | tr -d '\r')
  REST=$(echo "$ALL" | tr ':' '\n' | grep -vxF "$BAR" | paste -sd: -)
  if [ -n "$REST" ]; then on shell settings put secure enabled_accessibility_services "$REST"
  else on shell settings delete secure enabled_accessibility_services >/dev/null; fi
  sleep 1
  on shell settings put secure enabled_accessibility_services "${REST:+$REST:}$BAR"
  on shell settings put secure accessibility_enabled 1
fi
wait_bar ||
  { echo "The button bar is not running. Please run this script once more."; exit 1; }
echo "Done. Change the layout with scripts/config.sh; weather town: Alle Apps > hold 'Für Helfer' for 3 seconds."
