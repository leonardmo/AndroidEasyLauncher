#!/bin/sh
# Phone emulator: locked with a PIN, restarted, not unlocked. The alarm still has to ring. About 1 minute.
set -u
cd "$(dirname "$0")/../.."
S=emulator-5582
A() { adb -s $S "$@" </dev/null; }
U() { scripts/dev/ui.py $S "$@"; }
A shell input keyevent HOME; sleep 1
for T in Wecker "Neuen Wecker" Weiter "Jeden Tag" Klingelton "Sehr laut"; do U tap "$T" >/dev/null || echo "FAIL tap $T"; done
A shell locksettings set-pin 1234
A reboot; sleep 5; A wait-for-device
until [ "$(A shell getprop sys.boot_completed | tr -d '\r')" = 1 ]; do sleep 1; done
A root >/dev/null; sleep 2; A wait-for-device; sleep 4
echo "user state: $(A shell dumpsys user | grep -m1 -oE 'RUNNING_[A-Z]*')"
A shell settings put global auto_time 0; A shell "date 122506592026.55 >/dev/null"; sleep 12
FRONT=$(A shell dumpsys window displays | grep -m1 mCurrentFocus | grep -oE '[^ ./]*Activity')
if [ "$FRONT" = AlarmActivity ]; then echo "PASS rings before the first unlock"; else echo "FAIL in front: $FRONT"; fi
A shell dumpsys audio | grep state:started | grep -oE 'usage=USAGE_[A-Z]*' | sort | uniq -c
U shot .avd/reboot.png; U tap Ausschalten
A logcat -d -b crash | grep -A15 de.einfach | head -20
A shell settings put global auto_time 1; A shell input keyevent WAKEUP; A shell input swipe 540 1900 540 300; sleep 1; A shell input text 1234; A shell input keyevent ENTER; sleep 4
A shell am start -n de.einfach.start/.MainActivity >/dev/null 2>&1; sleep 3; U list | cut -c1-200
A shell locksettings clear --old 1234
