#!/usr/bin/env python3
"""Makes the two lists of the ad blocker (Ads.kt) out of EasyList and EasyList Germany. Run it again now and then:

  scripts/dev/ads/build.py

block.txt  what is not loaded: "host" or "host/beginning of the path"; "3 " before it: only on other people's websites
hide.txt   what is not shown: "selector" everywhere, "domain,domain##selector" there, "domain#@#selector" not there
           ("domain#@#*": nothing that is hidden everywhere)
Only the simple rules are taken; they are nearly all that matter for reading.
"""
import getpass
import pathlib
import re
import subprocess
import urllib.request

LISTS = ["https://easylist.to/easylistgermany/easylistgermany.txt", "https://easylist.to/easylist/easylist.txt"]
OUT = pathlib.Path(__file__).parents[3] / "app/src/main/assets/ads"
# Advertisements between Google's results look like results, and that is where tricksters pay to be.
OWN = ["google.*###tads", "google.*###tadsb", "google.*###bottomads", "google.*##.commercial-unit-mobile-top", "google.*##.commercial-unit-mobile-bottom", "google.*##[data-text-ad]"]
# What no browser understands.
ODD = re.compile(r":-abp|:has-text|:contains|:matches|:xpath|:style|:upward|:remove|:nth-ancestor|:min-text|\+js|\{")


def near(domains):
    """Rules for single websites only where German is read; the rest would be dead weight."""
    return any(d.lstrip("~").endswith((".de", ".at", ".ch", ".eu", ".net", ".info", ".org")) or "google." in d for d in domains.split(","))


block, hide, free = set(), list(OWN), set()
for number, url in enumerate(LISTS):
    for line in urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": "einfach-start-lists"}), timeout=60).read().decode().splitlines():
        if m := re.fullmatch(r"@@\|\|([a-z0-9.-]+)\^", line):
            free.add(m[1])
        elif (m := re.fullmatch(r"@@\|\|([a-z0-9.-]+)\^\$(generichide|ghide|elemhide|ehide)", line)) and near(m[1]):
            hide.append(m[1] + "#@#*")
        elif m := re.fullmatch(r"\|\|([a-z0-9.-]+)(\^|/[^*^$|]*)(\$third-party)?", line):
            block.add(("3 " if m[3] else "") + m[1] + (m[2] if m[2] != "^" else ""))
        elif (m := re.fullmatch(r"([^#!]*)(##|#@#)([^+^].*)", line)) and not ODD.search(m[3]):
            if not m[1] or number == 0 or near(m[1]):
                hide.append(line if m[1] else m[3])
# A few entries look by chance like something in the private list of scripts/check-privacy.sh. The check stays strict, they go.
private = pathlib.Path(subprocess.check_output(["git", "rev-parse", "--path-format=absolute", "--git-common-dir"], cwd=OUT.parent, text=True).strip()) / "info/privacy-denylist"
words = [w.strip() for w in private.read_text().splitlines() if w.strip() and w[0] != "#"] if private.exists() else []
stopped = re.compile("|".join(f"(?:{w})" for w in words + [re.escape(getpass.getuser())]), re.I).search


def passed(rule):
    if m := re.match(r"([^#]+)(#@?#.*)", rule):
        domains = [d for d in m[1].split(",") if not stopped(d)]
        rule = ",".join(domains) + m[2] if domains else ""
    return "" if stopped(rule) else rule


block, hide = {b for b in block if not stopped(b)}, [h for h in map(passed, hide) if h]
OUT.mkdir(parents=True, exist_ok=True)
(OUT / "block.txt").write_text("\n".join(sorted(b for b in block if b.split()[-1] not in free)) + "\n")
(OUT / "hide.txt").write_text("\n".join(dict.fromkeys(hide)) + "\n")
print(len(block), "blocked,", len(hide), "hidden")
