#!/bin/sh
# Phone emulator, needs internet: radio alarm, dead station, call during an alarm, hotspot, live layout. About 1 minute.
set -u
cd "$(dirname "$0")/../.."
S=emulator-5582 T=$(mktemp -d)
A() { adb -s $S "$@" </dev/null; }
U() { scripts/dev/ui.py $S "$@"; }
front() { A shell dumpsys window displays | grep -m1 mCurrentFocus | grep -oE '[^ ./]*Activity'; }
UID_=$(A shell dumpsys package de.einfach.start | grep -m1 userId= | tr -dc 0-9)
sound() { A shell dumpsys audio | grep "u/pid:$UID_" | grep state:started | sed 's/.*type:\([^ ]*\).*usage=USAGE_\([A-Z]*\).*/\1 \2/' | sort -u | tr '\n' ' '; }
# Waits up to 15 seconds: stations take about 5 to start.
await() { N=0; while [ $N -lt 15 ]; do case "$(sound)" in *"$2"*) break ;; esac; sleep 1; N=$((N + 1)); done; check "$1" "$(sound)" "$2"; }
check() { case "$2" in *"$3"*) echo "PASS $1 [$2]" ;; *) echo "FAIL $1: got '$2', expected '$3'" ;; esac; }
wizard() { A shell am start -n de.einfach.start/.MainActivity >/dev/null 2>&1; sleep 1; A shell input keyevent HOME; sleep 1
  for W in Wecker "Neuer Wecker" Weiter "Jeden Tag" "$1" "Sehr laut" "Probe"; do U tap "$W" >/dev/null || echo "FAIL tap $W"; done; }
A logcat -c
wizard "WDR 4"; U shot .avd/radio-1.png; await "radio alarm plays the stream" "MediaPlayer ALARM"
U tap "Radio weiterh" >/dev/null; await "radio goes on after getting up" "MediaPlayer MEDIA"
check "back on the home screen" "$(U list)" "Radio aus"; U shot .avd/radio-2.png
U tap "Radio aus" >/dev/null; sleep 1; check "radio off" "[$(sound)]" "[]"
echo '{"radioStations":[{"name":"Kaputt","stream":"https://example.invalid/x.mp3"}],"columns":3,"tiles":["@people","@alarm","@radio","@weather","@tv","@camera","@all"]}' > $T/c.json
scripts/config.sh push $S $T/c.json; U shot .avd/radio-3.png; check "layout changed while running" "$(U list)" "Fernsehen"
wizard Kaputt; await "dead station falls back to the tone" "AudioTrack ALARM"
A emu gsm call +4915550003 >/dev/null; sleep 5; check "a call silences the alarm" "$(front)[$(sound)]" "CallActivity[]"; U shot .avd/radio-4.png
A emu gsm cancel +4915550003 >/dev/null; sleep 2
scripts/config.sh reset $S; sleep 2; A shell input keyevent HOME; sleep 1; check "defaults are back" "$(U list)" "Zuletzt"
# The hotspot tile is not part of the default layout.
echo '{"tiles":["@people","@alarm",{"id":"@hotspot","label":"Tablet"},"@all"]}' > $T/h.json; scripts/config.sh push $S $T/h.json; sleep 2
case "$(U list)" in *"✓ an"*) U tap Tablet >/dev/null; sleep 6 ;; esac
U tap Tablet >/dev/null; sleep 5; check "hostapd runs" "$(A shell pidof hostapd >/dev/null && echo yes)" yes; check "one tap switches the hotspot on" "$(U list)" "✓ an"
U tap Tablet >/dev/null; sleep 5; check "and off" "$(U list | grep -c "✓ an") $(A shell dumpsys tethering | grep -c "TetheredState - lastError")" "0 0"; U shot .avd/radio-5.png; scripts/config.sh reset $S
A logcat -d | grep -E "EinfachWecker|EinfachHotspot" | cut -c1-220; A logcat -d -b crash | head -20; rm -r "$T"
