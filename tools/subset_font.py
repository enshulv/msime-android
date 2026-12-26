#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Builds the bundled Noto Sans SC fonts (Regular 400 / Medium 500) as small
static subsets.

Source: Google Fonts Noto Sans SC variable font (ofl/notosanssc, OFL-1.1).
The variable font defaults to wght=100 (Thin) and carries variation tables for
~65k glyphs, which made the APK grow by ~18 MB. This script instantiates the
variable font at wght=400 and wght=500 and subsets both to the characters the
IME can show: ASCII, punctuation, full-width forms, bopomofo, kana, arrows,
every GB2312 character, UI strings and the emoji/kaomoji/symbol tables.
Rare characters outside GB2312 fall back to the system CJK font.

Usage:
    pip install fonttools
    python3 tools/subset_font.py [path/to/NotoSansSC[wght].ttf]
"""
import glob
import os
import struct
import sys

from fontTools.ttLib import TTFont
from fontTools.varLib import instancer
from fontTools import subset

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ASSETS = os.path.join(ROOT, "app", "src", "main", "assets")
FONT_DIR = os.path.join(ROOT, "app", "src", "main", "res", "font")
DEFAULT_SOURCE = os.path.join(os.path.dirname(os.path.abspath(__file__)), "NotoSansSC[wght].ttf")


def read_dict_values(path):
    data = open(path, "rb").read()
    if data[:8] == b"MSDICT\0\0":
        sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "dictionary"))
        import packed

        return "".join(entry.text for entry in packed.read(path))
    if data[:8] != b"MSIME_D1":
        return ""
    count = struct.unpack_from("<I", data, 12)[0]
    off = 16
    out = []
    for _ in range(count):
        if off + 2 > len(data):
            break
        kl = struct.unpack_from("<H", data, off)[0]
        off += 2 + kl
        jl = struct.unpack_from("<H", data, off)[0]
        off += 2 + jl
        if off + 2 > len(data):
            break
        vl = struct.unpack_from("<H", data, off)[0]
        off += 2
        out.append(data[off:off + vl].decode("utf-8", "ignore"))
        off += vl + 4
    return "".join(out)


def collect():
    chars = set()
    for cp in range(0x20, 0x7F):
        chars.add(chr(cp))
    for start, end in [(0x3000, 0x303F), (0xFF00, 0xFFEF), (0x3100, 0x312F), (0x31A0, 0x31BF),
                       (0x3040, 0x30FF), (0x2190, 0x21FF), (0x2000, 0x206F), (0x00A0, 0x00FF)]:
        for cp in range(start, end + 1):
            chars.add(chr(cp))
    for cp in range(0x4E00, 0x9FFF + 1):
        ch = chr(cp)
        try:
            ch.encode("gb2312")
            chars.add(ch)
        except UnicodeEncodeError:
            pass
    dictionaries = os.path.join(ASSETS, "dict")
    for path in glob.glob(os.path.join(dictionaries, "*.dict")) + glob.glob(os.path.join(dictionaries, "*.msd")):
        for ch in read_dict_values(path):
            try:
                ch.encode("gb2312")
                chars.add(ch)
            except UnicodeEncodeError:
                pass
    for path in glob.glob(os.path.join(ASSETS, "dict", "*.tsv")):
        if os.path.basename(path) != "radical.tsv":
            chars.update(open(path, encoding="utf-8", errors="ignore").read())
    for pattern in ["app/src/main/java/**/*.kt", "app/src/main/res/layout/*.xml",
                    "app/src/main/res/values*/*.xml"]:
        for path in glob.glob(os.path.join(ROOT, pattern), recursive=True):
            chars.update(open(path, encoding="utf-8", errors="ignore").read())
    chars = {c for c in chars if c.isprintable() and c not in "\ufeff"}
    return "".join(sorted(chars))


def build(source, weight, target, text):
    font = TTFont(source)
    instance = instancer.instantiateVariableFont(font, {"wght": weight})
    options = subset.Options()
    options.layout_features = ["kern", "liga", "locl", "ccmp"]
    options.hinting = False
    options.name_IDs = ["*"]
    options.name_languages = ["*"]
    options.notdef_outline = True
    options.recommended_glyphs = True
    subsetter = subset.Subsetter(options)
    subsetter.populate(text=text)
    subsetter.subset(instance)
    instance.save(target)
    print("%s: %.2f MB" % (os.path.basename(target), os.path.getsize(target) / 1e6))


def main():
    source = sys.argv[1] if len(sys.argv) > 1 else DEFAULT_SOURCE
    if not os.path.exists(source):
        print("source font not found:", source)
        return 1
    text = collect()
    print("glyph candidates:", len(text))
    for old in ("noto_sans_sc_regular.xml", "noto_sans_sc_medium.xml", "noto_sans_sc.ttf"):
        path = os.path.join(FONT_DIR, old)
        if os.path.exists(path):
            os.remove(path)
    build(source, 400, os.path.join(FONT_DIR, "noto_sans_sc_regular.ttf"), text)
    build(source, 500, os.path.join(FONT_DIR, "noto_sans_sc_medium.ttf"), text)
    return 0


if __name__ == "__main__":
    sys.exit(main())
