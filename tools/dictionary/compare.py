#!/usr/bin/env python3
import argparse
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import legacy
import packed
import pinyin

PAIRS = {
    "pinyin": "pinyin.msd",
    "wubi": "wubi86.msd",
    "wubi98": "wubi98.msd",
    "wubixsj": "wubixsj.msd",
    "zhuyin": "zhuyin.msd",
    "english": "english.msd",
}


def first_old(entries, group):
    best = {}
    for e in entries:
        key = group(e.code)
        rank = (-e.weight, e.text.encode())
        if key not in best or rank < best[key][0]:
            best[key] = (rank, e)
    return {k: v[1] for k, v in best.items()}


def first_new(entries, group):
    best = {}
    for e in entries:
        key = group(e.code)
        rank = (-e.weight, e.text.encode())
        held = best.get(key)
        if held is None:
            best[key] = (rank, e.code, e)
        elif held[1] != e.code and rank < held[0]:
            best[key] = (rank, e.code, e)
    return {k: v[2] for k, v in best.items()}


def first_by_alias(entries, aliases):
    leading = {}
    for e in entries:
        key = pinyin.initials(e.code)
        if aliases.get(key, [None])[0] == e.text and (key not in leading or e.weight > leading[key].weight):
            leading[key] = e
    return leading


def classify(old_now, new):
    if old_now is None:
        return "old first word is gone"
    if new.weight > old_now:
        return "another word outweighs the old first one"
    if new.weight == old_now:
        return "equal weight, different tie order"
    return "lighter word ranked first"


def compare(name, old_entries, new_entries, aliases):
    if name == "pinyin":
        old_entries = [e for e in old_entries if not pinyin.has_latin_letter(e.text)]
    weights = {(e.code, e.text): e.weight for e in new_entries}
    missing = [(e.code, e.text) for e in old_entries if (e.code, e.text) not in weights]
    views = [("code", lambda c: c)]
    if name == "pinyin":
        views.append(("initials", pinyin.initials))
    differences = []
    totals = {}
    for view, group in views:
        old_first = first_old(old_entries, group)
        wanted = (e for e in new_entries if group(e.code) in old_first)
        if view == "initials":
            new_first = first_by_alias(wanted, aliases)
        else:
            new_first = first_new(wanted, group)
        totals[view] = len(old_first)
        for key, old in old_first.items():
            new = new_first.get(key)
            if new is None or new.text != old.text:
                reason = classify(weights.get((old.code, old.text)), new) if new else "code is gone"
                differences.append((view, key, old.text, old.weight, new.text if new else "", new.weight if new else 0, reason))
    return missing, totals, differences


def main():
    parser = argparse.ArgumentParser(description="Compare new dictionaries with the MSIME_D1 ones they replace.")
    parser.add_argument("--old", required=True)
    parser.add_argument("--new", required=True)
    parser.add_argument("--report", required=True, help="directory for the full difference lists")
    parser.add_argument("--pins", help="write the first choices that keep the old behaviour")
    args = parser.parse_args()
    pins = []
    os.makedirs(args.report, exist_ok=True)
    for name, target in PAIRS.items():
        old_entries = list(legacy.read(os.path.join(args.old, name + ".dict")))
        new_entries = list(packed.read(os.path.join(args.new, target)))
        aliases = packed.read_aliases(os.path.join(args.new, target))
        missing, totals, differences = compare(name, old_entries, new_entries, aliases)
        for view, key, old_text, *_ in differences:
            suffix = ":initials" if view == "initials" else ""
            pins.append("%s%s\t%s\t%s\n" % (target, suffix, key, old_text))
        reasons = {}
        for row in differences:
            reasons[row[0], row[6]] = reasons.get((row[0], row[6]), 0) + 1
        print(name, "old", len(old_entries), "new", len(new_entries), "missing pairs", len(missing), totals, reasons)
        with open(os.path.join(args.report, name + ".tsv"), "w", encoding="utf-8", newline="\n") as out:
            for row in missing:
                out.write("missing\t%s\t%s\n" % row)
            for row in differences:
                out.write("\t".join(map(str, row)) + "\n")

    if args.pins:
        with open(args.pins, "w", encoding="utf-8", newline="\n") as out:
            out.writelines(sorted(pins))


if __name__ == "__main__":
    main()
