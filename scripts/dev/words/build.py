#!/usr/bin/env python3
"""Makes app/src/main/assets/words/de.txt, the words the keyboard suggests: one a line, "word<TAB>weight" (1 to 255).

  build.py de_wordlist.combined.gz de_50k.txt

First file: LatinIME of the Android Open Source Project (dictionaries/, Apache 2.0): the words and how they are written.
Second file: github.com/hermitdave/FrequencyWords (content/2018/de, CC BY-SA 4.0): how often they are said.
"""
import gzip
import math
import os
import re
import sys

said = {}
for rank, line in enumerate(open(sys.argv[2], encoding="utf8"), 1):
    said.setdefault(line.split(" ")[0], rank)
def spoken(rank):
    return 250 - 12 * math.log2(rank)

# Nothing she should be offered by accident.
rude = re.compile(r"(schei(ß|ss)|arschl|fick|hure|nutte|titte|nigg|schlampe[n]?$|wichs|piss(e|t|en)?$|fotze|schwuchtel|miststück|mistkerl|"
                  r"vögelt$|gevögelt|bumst|porno|sexszene|sexsymbol)|^(arsch|sex|vögeln|möpse|ärsche|ärschen)$", re.I)
out = []
for line in gzip.open(sys.argv[1], "rt", encoding="utf8"):
    m = re.match(r" word=([^,]+),f=(\d+)", line)
    if not m or not re.fullmatch(r"[A-Za-zÄÖÜäöüßéèàêç][A-Za-zÄÖÜäöüßéèàêç'-]*", m[1]):
        continue
    word, f = m[1], int(m[2])
    if f < 15 or len(word) == 1 or rude.search(word):
        continue
    rank = said.get(word.lower())
    # Written often is worth something, said often is worth more: 1st word 250, 1000th 130, 50000th 63.
    weight = max(f * 0.55, spoken(rank)) if rank else f * 0.55
    if rank or f >= 55:
        out.append((word, max(1, min(255, round(weight)))))

# The first file comes from written texts and lacks what people say to each other: "du nimmst", "überhaupt", "Grüße".
have = {w for w, _ in out}
lower = {w.lower() for w in have}
english = {"seaquest", "breakfast", "aufgehalst", "best", "test", "trust", "chest", "ernest", "west", "forest", "quest", "first", "just", "last", "must", "most"}
for word, rank in said.items():
    if word in lower or rank > 40000 or rude.search(word) or word in english:
        continue
    if re.fullmatch(r"[äöü][a-zäöüß]{2,}|[a-zäöüß]{3,}st", word) and not word.startswith("überwachungsv"):
        out.append((word, max(1, round(spoken(rank)))))
for word in """Grüße Dankeschön Bitteschön Tschüs tschüs jawohl rüber sowas nee rauf raus rein meinetwegen deinetwegen reinkommen rauskommen
        hinfahren herkommen wehtun wehgetan verzeih probier probiere besorge besorg versprich beeil beeile herrje oje hoppla letztens
        könntet möchtet gratuliere vertrau versichere erledige zurückkomme genieß drück Türklingel wiederhaben ausgeruht""".split():
    if word not in have:
        out.append((word, round(spoken(said.get(word.lower(), 4000)))))
out = list(dict(out).items())
path = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../../../app/src/main/assets/words/de.txt")
with open(path, "w", encoding="utf8") as file:
    file.writelines(f"{w}\t{n}\n" for w, n in sorted(out))
print(len(out), "words")
