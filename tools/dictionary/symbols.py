import re
import unicodedata

import common
import packed

DIGITS = dict(zip(map(str, range(11)), "ling yi er san si wu liu qi ba jiu shi".split()))
SINGLE_SYLLABLE_NAMES = set("点 度 加 正 乘 叉 错 角 分 秒 左 右 上 下 圆 圈".split())
GROUP = re.compile(r"^\s+'/([^']*)':\s*\[(.*)\]\s*$")
ITEM = re.compile(r"\s*(?:'((?:[^']|'')*)'|\"([^\"]*)\"|([^,]+?))\s*(?:,|$)")
ENCLOSED = ("CIRCLED", "PARENTHESIZED", "FULL STOP")
DINGBAT_DIGITS = range(0x2780, 0x2794)


def _items(body):
    for quoted, double, bare in ITEM.findall(body):
        yield quoted.replace("''", "'") or double or bare


def _groups(source):
    inside = False
    for line in source:
        if line == "symbols:":
            inside = True
            continue
        if not inside:
            continue
        if line.strip().startswith("# Emoji"):
            return
        match = GROUP.match(line)
        if match:
            name = DIGITS.get(match.group(1), match.group(1))
            for symbol in _items(match.group(2)):
                yield name, symbol


def _named(source):
    for line in common.data_lines(source):
        name, reading, symbols = line.split("\t")
        if reading == "-":
            code = name
        else:
            syllables = reading.split("'")
            if len(syllables) == 1 and name not in SINGLE_SYLLABLE_NAMES:
                continue
            code = "".join(syllables)
        for symbol in symbols.split(" "):
            yield code, symbol


def _typst(source):
    for line in common.data_lines(source):
        name, symbol = line.split("\t")
        if symbol.strip():
            yield name.replace(".", ""), symbol


def _mixable(code, symbol):
    if len(code) < 2:
        return False
    if code in DIGITS.values():
        name = unicodedata.name(symbol[0], "")
        return len(symbol) == 1 and any(mark in name for mark in ENCLOSED)
    return True


def records(yaml_lines, codex_lines, name_lines):
    ordered = {}
    for source in (_groups(yaml_lines), _named(name_lines), _typst(codex_lines)):
        for code, symbol in source:
            if code.isascii() and code.isalpha() and not (len(symbol) == 1 and ord(symbol) in DINGBAT_DIGITS):
                ordered.setdefault((code.lower(), symbol), None)
    total = len(ordered)
    return [
        packed.Record(code, symbol, total - position, flags=1 if _mixable(code, symbol) else 0)
        for position, (code, symbol) in enumerate(ordered)
    ]
