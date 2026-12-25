#!/bin/sh
# Gives ONE device the keys of the video calls: its own for the doorbell, and those of the people who may call.
#   scripts/video.sh <serial>
# They come from ../EinfachStart-private/calls.json beside the repository (server/scripts/people.mjs), or $EINFACH_CALLS, and are
# never printed. Again after a person was added. Who is who is entered on the device: helper settings, "Videoanrufe".
# Only one device can use the key of the tablet.
set -eu
[ $# -eq 1 ] || { sed -n '2,7p' "$0"; exit 1; }
FILE=${EINFACH_CALLS:-$(cd "$(dirname "$0")/.." && pwd)/../EinfachStart-private/calls.json}
APP=de.einfach.start
adb -s "$1" shell pm grant $APP android.permission.CAMERA
adb -s "$1" shell pm grant $APP android.permission.RECORD_AUDIO
KEYS=$(python3 -c 'import json, sys
d = json.load(open(sys.argv[1])); keys = d["keys"]
print(json.dumps({"url": d["url"], "key": keys["tablet"], "people": {k: v for k, v in keys.items() if k not in ("tablet", "family")}, "family": keys.get("family", "")}))' "$FILE") ||
  { echo "No keys in $FILE"; exit 1; }
printf '%s\n' "$KEYS" | adb -s "$1" shell "run-as $APP sh -c 'umask 077; cat > no_backup/video.json'"
echo "$1 has the keys."
