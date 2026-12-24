#!/bin/sh
# Changes the layout of a running device. No build, no restart: it shows within a second.
#   scripts/config.sh edit  <serial>            open the device's own settings in $EDITOR, send on save
#   scripts/config.sh push  <serial> <file>     send a file as the device's own settings
#   scripts/config.sh pull  <serial>            print the device's own settings
#   scripts/config.sh show  <serial>            print the complete layout in use (defaults + own)
#   scripts/config.sh reset <serial>            back to the defaults in config/
#   scripts/config.sh key   <serial>            ask for the OpenRouter key (assistant) and store it on the device
# Every field is explained in docs/config.md. Only write what should differ from the defaults.
set -eu
[ $# -ge 2 ] || { sed -n '2,9p' "$0"; exit 1; }
ACTION=$1 SERIAL=$2 APP=de.einfach.start
TMP=$(mktemp -d); trap 'rm -rf "$TMP"' EXIT
inside() { adb -s "$SERIAL" shell run-as $APP "$@"; }
own() { inside cat files/config.json </dev/null 2>/dev/null || echo '{}'; }
send() {
  python3 -m json.tool "$1" >/dev/null || { echo "Not valid JSON, nothing sent."; exit 1; }
  # Written beside and renamed, so the app never reads half a file.
  adb -s "$SERIAL" shell "run-as $APP sh -c 'cat > files/config.json.new && mv files/config.json.new files/config.json'" < "$1"
  sleep 2
  ERROR=$(inside cat files/config-error.txt </dev/null 2>/dev/null || true)
  if [ -n "$ERROR" ]; then echo "The app refused it and keeps the last good layout: $ERROR"; exit 1; fi
  echo "Sent."
}
case $ACTION in
  pull) own ;;
  show) inside cat files/config-active.json </dev/null ;;
  push) send "${3:?file missing}" ;;
  edit)
    own | python3 -m json.tool --no-ensure-ascii --indent 2 > "$TMP/config.json"
    cp "$TMP/config.json" "$TMP/before.json"
    ${EDITOR:-nano} "$TMP/config.json"
    if cmp -s "$TMP/config.json" "$TMP/before.json"; then echo "Unchanged."; else send "$TMP/config.json"; fi ;;
  key)
    printf 'OpenRouter key (not shown): '; stty -echo; read -r KEY; stty echo; echo
    printf %s "$KEY" | adb -s "$SERIAL" shell "run-as $APP sh -c 'mkdir -p no_backup && cat > no_backup/openrouter-key'"
    echo "Stored. Check it on the device: Alle Apps > hold 'Für Helfer' > 8. Sprechen > Prüfen." ;;
  reset) inside rm -f files/config.json </dev/null; echo "Back to the defaults." ;;
  *) sed -n '2,9p' "$0"; exit 1 ;;
esac
