#!/usr/bin/env python3
"""Drives a test device by the words on its screen.

  ui.py <serial> tap TEXT | hold TEXT | list | shot FILE.png

The button bar over other apps is an accessibility overlay and does not show up here.
"""
import re
import subprocess
import sys
import time

serial, command, *rest = sys.argv[1:]


def sh(*args):
    return subprocess.run(["adb", "-s", serial, *args], capture_output=True, timeout=40).stdout


def nodes():
    # Removed first: if a dump fails, an old one would lie. Not on /sdcard, which is locked before the first unlock.
    sh("shell", "rm -f /data/local/tmp/u.xml; uiautomator dump /data/local/tmp/u.xml")
    xml = sh("shell", "cat /data/local/tmp/u.xml").decode()
    found = re.findall(
        r'<node[^>]*? text="([^"]*)"[^>]*? content-desc="([^"]*)"[^>]*? bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml
    )
    return [(text or desc, tuple(map(int, box))) for text, desc, *box in found if text or desc]


if command == "list":
    print(" | ".join(text.replace("&#10;", " / ") for text, _ in nodes()))
elif command == "shot":
    with open(rest[0], "wb") as f:
        f.write(sh("exec-out", "screencap", "-p"))
else:
    hits = nodes()
    # An exact match wins, so "Start" does not hit "Startseite".
    match = [n for n in hits if n[0] == rest[0]] or [n for n in hits if rest[0] in n[0]]
    if not match:
        sys.exit(f"NOT FOUND: {rest[0]}")
    text, (x1, y1, x2, y2) = match[0]
    x, y = (x1 + x2) // 2, (y1 + y2) // 2
    sh("shell", f"input swipe {x} {y} {x} {y} 2600" if command == "hold" else f"input swipe {x} {y} {x} {y} 90")
    time.sleep(1)
    print("ok", text)
