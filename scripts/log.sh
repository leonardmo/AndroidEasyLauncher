#!/bin/sh
# What happened on a device: the app's diary of the last two weeks and the pictures of reported problems.
#   scripts/log.sh <serial>          today's diary (add a date for another day: 2026-12-24)
#   scripts/log.sh <serial> all      everything into .avd/log-<time>/ (not tracked by git: the pictures are private)
set -eu
[ $# -ge 1 ] || { sed -n '2,4p' "$0"; exit 1; }
SERIAL=$1 APP=de.einfach.start DIARY=/data/user_de/0/de.einfach.start/files/diary
inside() { adb -s "$SERIAL" exec-out run-as $APP "$@" </dev/null; }
case ${2:-} in
  all)
    TO="$(cd "$(dirname "$0")/.." && pwd)/.avd/log-$(date +%Y-%m-%d_%H-%M)"
    mkdir -p "$TO"
    inside tar -cf - -C $DIARY . | tar -xf - -C "$TO"
    if inside ls files/reports >/dev/null 2>&1; then mkdir -p "$TO/reports"; inside tar -cf - -C files/reports . | tar -xf - -C "$TO/reports"; fi
    echo "$TO" ;;
  *) inside cat "$DIARY/${2:-$(adb -s "$SERIAL" shell date +%Y-%m-%d </dev/null | tr -d '\r')}.txt" ;;
esac
