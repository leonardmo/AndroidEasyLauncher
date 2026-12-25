#!/bin/sh
# Presses keys of a made-up keyboard and says which app is in front after each: it has to stay the same one.
#   scripts/dev/test-keys.sh <serial> [number of the key in Linux ...]     two at once: 125+48 (Windows key and B)
# "adb shell input" would not do: it goes past the filter. On a real device this needs its screen for half a minute.
# Right after an installation it takes the app some seconds until it stops keys. The plain key "Assistant" (583) cannot be stopped.
set -eu
S=$1; shift
[ $# -gt 0 ] || set -- 125 217 125+48 125+18 397 150 155 171 140 709 580 56+15
front() { # the app, and any window over it that has the keys
  adb -s "$S" shell 'dumpsys activity activities | grep topResumedActivity | head -1; dumpsys window | grep mCurrentFocus' | sed -n 's/.* \([^ }]*\/[^ }]*\).*/\1/p; s/.*mCurrentFocus=.* \([^ /}]*\)}.*/over it: \1/p' | tr '\n' ' '
}
echo "before: $(front)"
for K in "$@"; do
  A=${K%+*} B=${K#*+}
  key() { printf '{"id":1,"command":"inject","events":["EV_KEY",%s,%s,"EV_SYN","SYN_REPORT",0]}{"id":1,"command":"delay","duration":80}' "$1" "$2"; }
  # The letters make it a keyboard, Samsung's number (04e8) gives it Samsung's keys where there are any.
  { printf '{"id":1,"command":"register","name":"Testtastatur","vid":1256,"pid":41013,"bus":"usb","configuration":[{"type":"UI_SET_EVBIT","data":["EV_KEY"]},{"type":"UI_SET_KEYBIT","data":[%s]}]}{"id":1,"command":"delay","duration":1200}' \
      "$(seq -s, 1 127 | sed 's/,$//'),140,150,155,171,217,397,580,583,701,709,710,757,760"
    key "$A" 1; if [ "$A" != "$B" ]; then key "$B" 1; key "$B" 0; fi; key "$A" 0
    printf '{"id":1,"command":"delay","duration":1200}'
  } | adb -s "$S" shell uinput - >/dev/null
  echo "$K: $(front)"
  adb -s "$S" shell input keyevent HOME; sleep 0.5
done
