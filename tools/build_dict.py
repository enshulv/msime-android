#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Export the MSIME-Windows SQLite dictionary into the compact binary format
consumed by the Android C++ engine (MSIME_D1).

Usage:
    python3 tools/build_dict.py <MSIME-Windows/MetasequoiaImeDict/out> <out_dir>

Produces:
    pinyin.dict   pinyin words:  key='ni'hao' jp='nh' value='你好' weight=N
    english.dict  english words: key=lowercased word, value=display, weight=N
"""
import os
import sqlite3
import struct
import sys

MAGIC = b"MSIME_D1"

# Per-word-length caps: keep the dictionary useful on a phone without shipping
# all 4.8M rows.
# Per-key cap and per-table global cap (by weight). Keeps the shipped asset
# around 350k entries / ~15 MB while preserving every common word.
CAPS = {1: 80, 2: 24, 3: 10, 4: 6, 5: 4, 6: 3, 7: 2}
TOTAL_CAPS = {1: 1500, 2: 3600, 3: 3000, 4: 2200, 5: 800, 6: 420, 7: 300}
OTHERS_CAP = 3
OTHERS_TOTAL_CAP = 1200


def pack_entry(out, key, jp, value, weight):
    kb = key.encode("utf-8")
    jb = jp.encode("utf-8")
    vb = value.encode("utf-8")
    out.write(struct.pack("<H", len(kb)))
    out.write(kb)
    out.write(struct.pack("<H", len(jb)))
    out.write(jb)
    out.write(struct.pack("<H", len(vb)))
    out.write(vb)
    out.write(struct.pack("<i", max(-2147483647, min(2147483647, int(weight)))))


def export_pinyin(src_db, dst):
    con = sqlite3.connect(src_db)
    con.text_factory = str
    rows = []  # (key, jp, value, weight)
    seen = set()
    tables = [r[0] for r in con.execute(
        "select name from sqlite_master where type='table' order by name")]
    stats = {}
    for table in tables:
        if table.startswith("tbl_") and table.split("_")[1].isdigit():
            n = int(table.split("_")[1])
            cap = CAPS.get(n, 5)
        elif table.startswith("tbl_others_"):
            n = 8
            cap = OTHERS_CAP
        elif table == "latin_words":
            n = 0
            cap = 100000
        else:
            continue
        total_cap = OTHERS_TOTAL_CAP if table.startswith("tbl_others_") else TOTAL_CAPS.get(n, 5000)
        count = 0
        # weight DESC keeps the best rows per key; we then cap per key and per table.
        per_key = {}
        cur = con.execute(
            "select key, value, weight from %s order by weight desc" % table)
        for key, value, weight in cur:
            if not key or not value:
                continue
            k = per_key.get(key, 0)
            if k >= cap:
                continue
            ident = (key, value)
            if ident in seen:
                continue
            seen.add(ident)
            per_key[key] = k + 1
            jp = "".join(seg[0] for seg in key.split("'") if seg)
            rows.append((key, jp, value, int(weight or 0)))
            count += 1
            if count >= total_cap:
                break
        stats[table] = count
    con.close()
    rows.sort(key=lambda r: (r[0], -r[3], r[2]))
    with open(dst, "wb") as out:
        out.write(MAGIC)
        out.write(struct.pack("<II", 1, len(rows)))
        for key, jp, value, weight in rows:
            pack_entry(out, key, jp, value, weight)
    print("pinyin.dict: %d entries, %.1f MB" % (len(rows), os.path.getsize(dst) / 1e6))
    return stats


def export_english(src_db, dst, cap=60000):
    con = sqlite3.connect(src_db)
    rows = []
    cur = con.execute(
        "select word, display, weight from english_words order by weight desc limit ?", (cap,))
    for word, display, weight in cur:
        if not word or not word.isascii():
            continue
        rows.append((word.lower(), display, int(weight or 0)))
    con.close()
    # dedupe by (key, value)
    uniq = {}
    for key, display, weight in rows:
        uniq.setdefault((key, display), weight)
    items = sorted(((k, "", v, w) for (k, v), w in uniq.items()), key=lambda r: (r[0], -r[3]))
    with open(dst, "wb") as out:
        out.write(MAGIC)
        out.write(struct.pack("<II", 2, len(items)))
        for key, jp, value, weight in items:
            pack_entry(out, key, jp, value, weight)
    print("english.dict: %d entries, %.1f MB" % (len(items), os.path.getsize(dst) / 1e6))


def export_wubi(src_db, dst, per_key=10, total_cap=90000):
    """Export the wubi86 table as a key=code dictionary (version 1 layout)."""
    con = sqlite3.connect(src_db)
    rows = []
    seen = set()
    cur = con.execute("select key, value, weight from wubi86 order by weight desc")
    per = {}
    for key, value, weight in cur:
        if not key or not value:
            continue
        k = per.get(key, 0)
        if k >= per_key:
            continue
        ident = (key, value)
        if ident in seen:
            continue
        seen.add(ident)
        per[key] = k + 1
        rows.append((key, "", value, int(weight or 0)))
        if len(rows) >= total_cap:
            break
    con.close()
    rows.sort(key=lambda r: (r[0], -r[3], r[2]))
    with open(dst, "wb") as out:
        out.write(MAGIC)
        out.write(struct.pack("<II", 1, len(rows)))
        for key, jp, value, weight in rows:
            pack_entry(out, key, jp, value, weight)
    print("wubi.dict: %d entries, %.1f MB" % (len(rows), os.path.getsize(dst) / 1e6))


def main():
    if len(sys.argv) < 3:
        print(__doc__)
        return 1
    src_dir, out_dir = sys.argv[1], sys.argv[2]
    os.makedirs(out_dir, exist_ok=True)
    stats = export_pinyin(os.path.join(src_dir, "msime.db"),
                          os.path.join(out_dir, "pinyin.dict"))
    for k in sorted(stats):
        print("  %-18s %d" % (k, stats[k]))
    eng = os.path.join(src_dir, "english.db")
    if os.path.exists(eng):
        export_english(eng, os.path.join(out_dir, "english.dict"))
    export_wubi(os.path.join(src_dir, "msime.db"), os.path.join(out_dir, "wubi.dict"))
    return 0


if __name__ == "__main__":
    sys.exit(main())
