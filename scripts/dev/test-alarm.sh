#!/bin/sh
# Rings a real alarm on the phone emulator: with the screen off, snoozed, and with radio. About 1 minute.
# Pictures land in .avd/alarm-*.png. The emulator's clock is moved and set back at the end.
set -u
cd "$(dirname "$0")/../.."
S=emulator-5582
A() { adb -s $S "$@" </dev/null; }
U() { scripts/dev/ui.py $S "$@"; }
front() { A shell dumpsys window displays | grep -m1 mCurrentFocus | grep -oE '[^ ./]*Activity|Shade|Keyguard'; }
sound() {
  A shell dumpsys audio | awk '/- STREAM_ALARM:/{f=1} f&&/streamVolume/{print "  alarm volume" $0; exit}'
  A shell dumpsys audio | grep "u/pid:$(A shell dumpsys package de.einfach.start | grep -m1 userId= | tr -dc 0-9)" | grep state:started | grep -oE 'usage=USAGE_[A-Z]*' | sort | uniq -c
}
clock() { A shell "date $1 >/dev/null; am broadcast -a android.intent.action.TIME_SET >/dev/null 2>&1"; }
check() { if [ "$2" = "$3" ]; then echo "PASS $1"; else echo "FAIL $1: got '$2', expected '$3'"; fi; }

A root >/dev/null; sleep 1; A wait-for-device
A shell settings put global auto_time 0
A shell am force-stop de.einfach.start; A shell run-as de.einfach.start rm -f /data/user_de/0/de.einfach.start/shared_prefs/alarms.xml
A logcat -c
clock 122320002026.00; A shell am start -n de.einfach.start/.MainActivity >/dev/null; sleep 3
echo "-- alarm tone, very loud, once, screen off"
for T in Wecker "Neuen Wecker" Weiter "Nur einmal" Klingelton "Sehr laut"; do U tap "$T" >/dev/null || echo "FAIL tap $T"; done
U shot .avd/alarm-1.png; U tap Fertig >/dev/null
check "tile shows the next alarm" "$(U list | grep -o 'morgen 7:00')" "morgen 7:00"
A shell input keyevent SLEEP; clock 122406592026.56; sleep 8
check "alarm page in front over the lock screen" "$(front)" AlarmActivity; sound; U shot .avd/alarm-2.png
U tap "Noch 10" >/dev/null; sleep 1; check "snooze silences it" "$(sound | grep -c ALARM)" 0
A shell input keyevent SLEEP; clock 122407102026.10; sleep 1; clock 122407102026.58; sleep 6
check "rings again after 10 minutes" "$(front)" AlarmActivity
U tap Ausschalten >/dev/null; sleep 1; echo "after:"; sound
check "a one-time alarm is off afterwards" "$(A shell input keyevent WAKEUP; A shell wm dismiss-keyguard; A shell am start -n de.einfach.start/.MainActivity >/dev/null 2>&1; sleep 1; U list | grep -o 'Wecker | ist aus')" "Wecker | ist aus"
A shell settings put global auto_time 1
A logcat -d | grep EinfachWecker; A logcat -d -b crash | head -20
