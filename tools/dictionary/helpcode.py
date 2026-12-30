#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
# SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
import argparse
import csv
import hashlib
import io
import os
import re
import sys

COMMIT = "5d9b3a973c8ed64465bafb2154d6dc4f919315cf"
SOURCE = "https://raw.githubusercontent.com/amzxyz/rime-wanxiang/%s/custom/aux_code.csv" % COMMIT
SOURCE_SHA256 = "7c53eb354fc1fc4fb7a7b87a9aea0c6204346234ed70bb36375957f80c8c7131"
TARGET_DIR = "app/src/main/assets/helpcode"
CHARACTERS_DIR = os.path.join(os.path.dirname(os.path.abspath(__file__)), "helpcode_characters")
TABLES = {
    "ziranma": ("自然码", "自然码辅助码"),
    "xiaohe": ("野鹤", "小鹤辅助码"),
    "shouyou2_0": ("首右", "首右 2.0 辅助码"),
}


def header(name):
    column, title = TABLES[name]
    return (
        "# %s。来源：万象 amzxyz/rime-wanxiang@%s custom/aux_code.csv 的「%s」列，作者 amzxyz，CC BY 4.0。\n"
        % (title, COMMIT[:10], column)
        + "# 作过修改：只保留编码，去掉部件说明，裁去未收的字；一个字的几种编码用 | 隔开，第一个是候选旁显示的。"
        "编码方案属于原作者，作者提出要求就移除。\n"
    )


TRAILING_CODE = re.compile(r"[a-z]{2}$")


def codes(cell):
    found = []
    for part in cell.split("｜"):
        match = TRAILING_CODE.search(part.strip())
        if match and match.group() not in found:
            found.append(match.group())
    return found


def characters(name):
    with open(os.path.join(CHARACTERS_DIR, name + ".txt"), encoding="utf-8") as source:
        return frozenset(line for line in source.read().split("\n") if line and not line.startswith("#"))


def table(text, name, kept):
    rows = csv.reader(io.StringIO(text))
    column = next(rows).index(TABLES[name][0])
    lines = [header(name)]
    seen = set()
    for row in rows:
        character = row[0]
        found = codes(row[column]) if len(row) > column else []
        if character not in kept or character in seen or not found:
            continue
        seen.add(character)
        lines.append("%s=%s\n" % (character, "|".join(found)))
    return "".join(lines)


def main(argv=None):
    parser = argparse.ArgumentParser(description="Build the helpcode tables from the locked source.")
    parser.add_argument("source", help="aux_code.csv downloaded from " + SOURCE)
    parser.add_argument("--out", default=TARGET_DIR, help="directory that receives the tables")
    args = parser.parse_args(argv)
    with open(args.source, "rb") as source:
        content = source.read()
    if hashlib.sha256(content).hexdigest() != SOURCE_SHA256:
        print("%s does not match the locked source %s" % (args.source, SOURCE), file=sys.stderr)
        return 1
    for name in TABLES:
        with open(os.path.join(args.out, name + ".txt"), "w", encoding="utf-8", newline="\n") as out:
            out.write(table(content.decode("utf-8-sig"), name, characters(name)))
    return 0


if __name__ == "__main__":
    sys.exit(main())
