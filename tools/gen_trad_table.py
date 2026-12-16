#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Regenerate engine/src/trad_data.inc from OpenCC ST/TS character tables.

Usage:
    python3 tools/gen_trad_table.py [cache_dir]

Downloads STCharacters.txt / TSCharacters.txt (Apache-2.0) from the OpenCC
repository into cache_dir (default: tools/.opencc-cache) and writes the sorted
single-character mapping tables used by engine/src/punctuation.cpp.
"""
import os
import sys
import urllib.request

BASE = "https://raw.githubusercontent.com/BYVoid/OpenCC/master/data/dictionary/"
FILES = ("STCharacters.txt", "TSCharacters.txt")


def load(path):
    mapping = {}
    for line in open(path, encoding="utf-8"):
        line = line.strip()
        if not line or line.startswith("#"):
            continue
        parts = line.split("\t")
        if len(parts) < 2:
            continue
        key = parts[0].strip()
        values = [v for v in parts[1].split() if v]
        if len(key) != 1 or not values or len(values[0]) != 1:
            continue
        if ord(key) != ord(values[0]):
            mapping[ord(key)] = ord(values[0])
    return mapping


def write_table(f, name, mapping):
    f.write("static const CharMapEntry %s[] = {\n" % name)
    items = sorted(mapping.items())
    for i in range(0, len(items), 4):
        chunk = items[i:i + 4]
        f.write("    " + " ".join("{0x%04X, 0x%04X}," % (k, v) for k, v in chunk) + "\n")
    f.write("};\n")


def main():
    cache = sys.argv[1] if len(sys.argv) > 1 else os.path.join(os.path.dirname(__file__), ".opencc-cache")
    os.makedirs(cache, exist_ok=True)
    for name in FILES:
        target = os.path.join(cache, name)
        if not os.path.exists(target):
            print("downloading", name)
            urllib.request.urlretrieve(BASE + name, target)
    s2t = load(os.path.join(cache, "STCharacters.txt"))
    t2s = load(os.path.join(cache, "TSCharacters.txt"))
    out = os.path.join(os.path.dirname(__file__), "..", "engine", "src", "trad_data.inc")
    with open(out, "w", encoding="utf-8", newline="\n") as f:
        f.write("// Generated from OpenCC STCharacters.txt / TSCharacters.txt (Apache-2.0).\n")
        f.write("// Single-character Simplified <-> Traditional mappings, sorted by key.\n")
        write_table(f, "kSimplifiedToTraditional", s2t)
        write_table(f, "kTraditionalToSimplified", t2s)
    print("wrote %s (s2t=%d, t2s=%d)" % (out, len(s2t), len(t2s)))


if __name__ == "__main__":
    main()
