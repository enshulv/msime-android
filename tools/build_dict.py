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
TOTAL_CAPS = {1: 1600, 2: 3800, 3: 5200, 4: 3800, 5: 2600, 6: 1800, 7: 1400}
OTHERS_CAP = 3
OTHERS_TOTAL_CAP = 1500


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
    # Substring weights from the 2-4 syllable tables: long-word ties (weight 10
    # is shared by tens of thousands of entries) are broken by how well their
    # character substrings match real dictionary words, so common phrases
    # (中华人民共和国, 马克思主义, 床前明月光) survive the budget cut.
    import math
    sub_log = {}
    for n in (2, 3, 4):
        for ch in "abcdefghijklmnopqrstuvwxyz":
            try:
                for value, weight in con.execute(
                        "select value, weight from tbl_%d_%s" % (n, ch)):
                    if value and 2 <= len(value) <= 4:
                        w = math.log10(float(weight or 0) + 1.0)
                        if w > sub_log.get(value, 0.0):
                            sub_log[value] = w
            except Exception:
                pass

    def substring_score(text):
        total = 0.0
        n = len(text)
        for i in range(n):
            for length in range(2, 5):
                if i + length <= n:
                    total += sub_log.get(text[i:i + length], 0.0)
        return total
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
        entries = []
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
            entries.append((key, jp, value, int(weight or 0)))
        # Long-word tables (5+ syllables) have tens of thousands of weight-tied
        # entries; rank ties by how common their characters are so everyday long
        # phrases (中华人民共和国, 床前明月光) survive the budget cut.
        if n >= 5 or table.startswith("tbl_others_"):
            entries.sort(key=lambda r: (-r[3], -substring_score(r[2]), r[2]))
        entries = entries[:total_cap]
        for key, jp, value, weight in entries:
            rows.append((key, jp, value, weight))
        count = len(entries)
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


def export_wubi(src_db, dst, per_key=10, total_cap=90000, table="wubi86"):
    """Export a wubi code table as a key=code dictionary (version 1 layout)."""
    con = sqlite3.connect(src_db)
    rows = []
    seen = set()
    cur = con.execute("select key, value, weight from %s order by weight desc" % table)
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
    print("%s: %d entries, %.1f MB" % (os.path.basename(dst), len(rows), os.path.getsize(dst) / 1e6))


def export_zhuyin(src_dir, dst, per_key=24, total_cap=90000):
    """Export msime-zhuyin.db (bopomofo keys with tone marks) as a dictionary."""
    db = os.path.join(src_dir, "msime-zhuyin.db")
    if not os.path.exists(db):
        print("msime-zhuyin.db missing; skipping zhuyin.dict")
        return
    con = sqlite3.connect(db)
    rows = []
    seen = set()
    per = {}
    for key, text, weight in con.execute("select key, text, weight from entries order by weight desc"):
        if not key or not text:
            continue
        k = per.get(key, 0)
        if k >= per_key:
            continue
        ident = (key, text)
        if ident in seen:
            continue
        seen.add(ident)
        per[key] = k + 1
        rows.append((key, "", text, int(weight or 0)))
        if len(rows) >= total_cap:
            break
    con.close()
    rows.sort(key=lambda r: (r[0], -r[3], r[2]))
    with open(dst, "wb") as out:
        out.write(MAGIC)
        out.write(struct.pack("<II", 1, len(rows)))
        for key, jp, value, weight in rows:
            pack_entry(out, key, jp, value, weight)
    print("zhuyin.dict: %d entries, %.1f MB" % (len(rows), os.path.getsize(dst) / 1e6))


def export_local_tables(src_dir, out_dir):
    """Export emoji / kaomoji / symbol tables from others.db as TSV assets."""
    db = os.path.join(src_dir, "others.db")
    if not os.path.exists(db):
        print("others.db missing; skipping local tables")
        return
    con = sqlite3.connect(db)

    # ---- emoji: key -> emoji (order ascending = more common first) ----
    emoji_keys = {}  # (key, emoji) -> order
    emoji_order = {}
    for emoji, category, order, keywords, pinyin in con.execute(
            "select emoji, category, sort_order, keywords, pinyin from emoji"):
        emoji_order[emoji] = order
        keys = set()
        for token in (pinyin or "").split():
            t = token.strip().lower()
            if t:
                keys.add(t)
                if t.isalpha():
                    keys.add("".join(seg[0] for seg in _split_pinyin_hint(t)))
        for token in (keywords or "").split():
            if token and not token.startswith("keycap"):
                keys.add(token.lower())
        for key in keys:
            if not key:
                continue
            prev = emoji_keys.get((key, emoji))
            if prev is None or order < prev:
                emoji_keys[(key, emoji)] = order
    for key, emoji, order in con.execute("select key, emoji, sort_order from emoji_pinyin"):
        k = (key or "").strip().lower()
        if not k:
            continue
        prev = emoji_keys.get((k, emoji))
        if prev is None or order < prev:
            emoji_keys[(k, emoji)] = order
    emoji_rows = sorted(((k, e, o) for (k, e), o in emoji_keys.items()), key=lambda r: (r[0], r[2]))
    with open(os.path.join(out_dir, "emoji.tsv"), "w", encoding="utf-8", newline="\n") as f:
        for key, emoji, order in emoji_rows:
            f.write("%s\t%s\t%d\n" % (key, emoji, order))
    print("emoji.tsv: %d keys, %.1f MB" % (len(emoji_rows), os.path.getsize(os.path.join(out_dir, "emoji.tsv")) / 1e6))

    # ---- emoji catalog (for the emoji picker panel) ----
    catalog = list(con.execute("select emoji, category, sort_order from emoji order by sort_order asc"))
    with open(os.path.join(out_dir, "emoji_catalog.tsv"), "w", encoding="utf-8", newline="\n") as f:
        for emoji, category, order in catalog:
            f.write("%s\t%s\t%d\n" % (emoji, category, order))

    # ---- kaomoji: key -> kaomoji ----
    kao_keys = {}
    for pinyin, jianpin, kaomoji, order in con.execute(
            "select pinyin, jianpin, kaomoji, sort_order from kaomoji"):
        for key in ((pinyin or "").strip().lower(), (jianpin or "").strip().lower()):
            if not key:
                continue
            prev = kao_keys.get((key, kaomoji))
            if prev is None or order < prev:
                kao_keys[(key, kaomoji)] = order
    for kaomoji, order, keywords in con.execute(
            "select kaomoji, sort_order, keywords from kaomoji_catalog"):
        for token in (keywords or "").split():
            key = token.strip().lower()
            if not key:
                continue
            prev = kao_keys.get((key, kaomoji))
            if prev is None or order < prev:
                kao_keys[(key, kaomoji)] = order
    kao_rows = sorted(((k, v, o) for (k, v), o in kao_keys.items()), key=lambda r: (r[0], r[2]))
    with open(os.path.join(out_dir, "kaomoji.tsv"), "w", encoding="utf-8", newline="\n") as f:
        for key, kaomoji, order in kao_rows:
            f.write("%s\t%s\t%d\n" % (key, kaomoji, order))
    print("kaomoji.tsv: %d keys, %.1f MB" % (len(kao_rows), os.path.getsize(os.path.join(out_dir, "kaomoji.tsv")) / 1e6))

    # ---- symbols grouped by parent_category ----
    short_names = {
        "标点": "标点", "数学": "数学", "序号": "序号", "单位": "单位",
        "箭头与图形": "箭头", "字母": "字母", "假名与韩文": "假名",
        "汉字部件": "部件", "数学字母": "数符", "杂项": "杂项",
    }
    order_names = ["标点", "数学", "序号", "单位", "箭头与图形", "字母", "假名与韩文",
                   "汉字部件", "数学字母", "杂项"]
    groups = {name: {} for name in order_names}
    for symbol, category, parent, order, keywords in con.execute(
            "select symbol, category, parent_category, sort_order, keywords from symbol_catalog"):
        if parent not in groups:
            continue
        prev = groups[parent].get(symbol)
        if prev is None or order < prev:
            groups[parent][symbol] = order
    punctuation = groups["标点"]
    punctuation.setdefault("￥", punctuation.get("·", 0))
    with open(os.path.join(out_dir, "symbols.tsv"), "w", encoding="utf-8", newline="\n") as f:
        for parent in order_names:
            items = sorted(groups[parent].items(), key=lambda kv: kv[1])
            short = short_names.get(parent, parent)
            for symbol, order in items:
                f.write("%s\t%s\t%d\n" % (short, symbol, order))
    print("symbols.tsv: %.1f MB" % (os.path.getsize(os.path.join(out_dir, "symbols.tsv")) / 1e6))
    con.close()


def _split_pinyin_hint(token):
    """Best-effort pinyin syllable split for generating jianpin keys."""
    try:
        from functools import lru_cache
        import re
        # Syllable set is embedded from the engine data file if available.
        data = os.path.join(os.path.dirname(__file__), "..", "engine", "src", "syllable_data.inc")
        raw = open(data, encoding="utf-8").read()
        syllables = set(re.findall(r'"([a-z]+)"', raw))
        if not syllables:
            return [token]
        n = len(token)
        @lru_cache(maxsize=None)
        def cut(pos):
            if pos == n:
                return ()
            for end in range(min(n, pos + 6), pos, -1):
                piece = token[pos:end]
                if piece in syllables:
                    rest = cut(end)
                    if rest is not None:
                        return (piece,) + rest
            return None
        result = cut(0)
        return list(result) if result else [token]
    except Exception:
        return [token]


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
    export_wubi(os.path.join(src_dir, "msime.db"), os.path.join(out_dir, "wubi.dict"), table="wubi86")
    export_wubi(os.path.join(src_dir, "msime.db"), os.path.join(out_dir, "wubi98.dict"), table="wubi98")
    export_wubi(os.path.join(src_dir, "msime.db"), os.path.join(out_dir, "wubixsj.dict"), table="wubixsj")
    export_zhuyin(src_dir, os.path.join(out_dir, "zhuyin.dict"))
    export_local_tables(src_dir, out_dir)
    return 0


if __name__ == "__main__":
    sys.exit(main())
