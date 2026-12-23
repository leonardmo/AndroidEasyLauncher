#!/bin/sh
# Adds made-up contacts to a test emulator: scripts/dev/add-contacts.sh emulator-5582
set -eu
case ${1:-} in emulator-*) ;; *) echo "Emulators only."; exit 1 ;; esac
on() { adb -s "$1" shell "$2" </dev/null; }
[ -z "$(on "$1" 'content query --uri content://com.android.contacts/raw_contacts --projection _id' | grep Row:)" ] || { echo "Contacts exist already."; exit 0; }
add() { # serial, name, number, starred
  on "$1" "content insert --uri content://com.android.contacts/raw_contacts --bind account_type:n: --bind account_name:n: --bind starred:i:$4"
  ID=$(on "$1" 'content query --uri content://com.android.contacts/raw_contacts --projection _id --sort _id' | tail -1 | sed 's/.*_id=\([0-9]*\).*/\1/')
  D=content://com.android.contacts/data
  on "$1" "content insert --uri $D --bind raw_contact_id:i:$ID --bind mimetype:s:vnd.android.cursor.item/name --bind data1:s:'$2'"
  on "$1" "content insert --uri $D --bind raw_contact_id:i:$ID --bind mimetype:s:vnd.android.cursor.item/phone_v2 --bind data1:s:'$3' --bind data2:i:2"
}
add "$1" "Anna" "+4915550001" 1
add "$1" "Bernd" "+4915550002" 1
add "$1" "Clara" "+4915550003" 1
add "$1" "Doktor Weber" "+4915550004" 0
add "$1" "Taxi" "+4915550005" 0
