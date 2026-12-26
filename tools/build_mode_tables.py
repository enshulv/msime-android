#!/usr/bin/env python3
import argparse
import hashlib
import re
import struct
import sys
import unicodedata
import urllib.request
from pathlib import Path

sys.dont_write_bytecode = True

SEED = "https://raw.githubusercontent.com/metasequoiaime/msime-seed-dicts/c8fbcc844cd2ad486ad8726edd6f5156bb9eb74e/sources/symbols/"
CHAIZI = "https://raw.githubusercontent.com/kfcd/chaizi/e177ab54ce4edf255315a60593ffecbd8167e96b/"
PINYIN = "https://raw.githubusercontent.com/mozillazg/pinyin-data/5294a278fbb187bd8fe966b7e83151e0416f22b3/"

SOURCES = {
    "wanxiang_symbols.yaml": (SEED, "8cd64dd226ccdddc0771085ad4d072c19713529ec02c9f4c00d97e6fd6e4c8df"),
    "symbol-names.tsv": (SEED, "122ed4989d9bc5302d055f693dc85104bc7797501ac454f890f434491bc58530"),
    "codex_sym.txt": (SEED, "859ea5a9f63f24d336d4fd7cd73d621584aa549ea724ce65dbbc494e0d331f4c"),
    "chaizi-jt.txt": (CHAIZI, "c341a99fc6a4a4f3169279c451ca55057a22603a5d7a520094378f65e817ad26"),
    "pinyin.txt": (PINYIN, "5242bb4fb1efe352a9eeda8276c00cb6a503560f2c4a579382e9e2691e9846dc"),
}

DIGIT_CODES = ("ling", "yi", "er", "san", "si", "wu", "liu", "qi", "ba", "jiu", "shi")
SINGLE_SYLLABLE_NAMES = set("点度加正乘叉错角分秒左右上下圆圈")
ORDINAL_SHAPES = re.compile(r"CIRCLED|PARENTHESIZED|FULL STOP")
SANS_SERIF_DINGBAT_DIGITS = range(0x2780, 0x2794)
LETTERS = re.compile(r"[a-z]+")


def fetch(name, cache):
    base, digest = SOURCES[name]
    path = cache / name
    if not path.exists():
        with urllib.request.urlopen(base + name, timeout=60) as response:
            path.write_bytes(response.read())
    actual = hashlib.sha256(path.read_bytes()).hexdigest()
    if actual != digest:
        sys.exit(f"{path}: SHA256 {actual} does not match {digest}")
    return path.read_text(encoding="utf-8")


def visible(symbol):
    if not symbol or any(ord(ch) in SANS_SERIF_DINGBAT_DIGITS for ch in symbol):
        return False
    for ch in symbol:
        category = unicodedata.category(ch)
        if category[0] == "Z" or category in ("Cc", "Cf", "Co", "Cs"):
            return False
    return True


def flow_items(text):
    items, current, quote = [], "", None
    position = 0
    while position < len(text):
        ch = text[position]
        if quote:
            if ch == "\\" and quote == '"':
                current += text[position + 1]
                position += 1
            elif ch == "'" and quote == "'" and text[position + 1:position + 2] == "'":
                current += "'"
                position += 1
            elif ch == quote:
                quote = None
            else:
                current += ch
        elif ch in "\"'" and not current.strip():
            quote, current = ch, ""
        elif ch in ",]":
            items.append(current.strip())
            current = ""
            if ch == "]":
                return items
        else:
            current += ch
        position += 1
    raise ValueError(f"unterminated list: {text[:60]}")


def wanxiang_groups(text):
    body = text.split("\nsymbols:\n", 1)[1]
    for line in body.split("\n"):
        if line.strip().startswith("# Emoji 分类"):
            return
        match = re.match(r"\s+'/([^']+)':\s*\[(.*)$", line)
        if match:
            yield match.group(1), flow_items(match.group(2))


def symbol_rows(wanxiang, names, codex):
    for group, symbols in wanxiang_groups(wanxiang):
        numeric = group.isdigit() and int(group) < len(DIGIT_CODES)
        code = DIGIT_CODES[int(group)] if numeric else group
        for symbol in symbols:
            yield code, symbol, numeric
    for line in names.split("\n"):
        if not line or line.startswith("#"):
            continue
        name, pinyin, symbols = line.split("\t")
        if pinyin == "-" or ("'" not in pinyin and name not in SINGLE_SYLLABLE_NAMES):
            continue
        for symbol in symbols.split(" "):
            yield pinyin.replace("'", ""), symbol, False
    for line in codex.split("\n"):
        if not line or line.startswith("#") or "\t" not in line:
            continue
        name, symbol = line.split("\t", 1)
        yield name.replace(".", ""), symbol, False


def mixable(code, symbol, numeric):
    if len(code) < 2:
        return False
    if not numeric:
        return True
    return len(symbol) == 1 and bool(ORDINAL_SHAPES.search(unicodedata.name(symbol, "")))


def build_symbols(wanxiang, names, codex):
    seen, lines = set(), []
    for code, symbol, numeric in symbol_rows(wanxiang, names, codex):
        code = code.lower()
        if not LETTERS.fullmatch(code) or not visible(symbol) or (code, symbol) in seen:
            continue
        seen.add((code, symbol))
        lines.append(f"{code}\t{symbol}\t{int(mixable(code, symbol, numeric))}")
    return lines


def toneless(syllable):
    out = ""
    for ch in unicodedata.normalize("NFD", syllable):
        if ch == "\u0308" and out.endswith("u"):
            out = out[:-1] + "v"
        elif not unicodedata.combining(ch):
            out += ch
    return out


def readings_by_character(text):
    table = {}
    for line in text.split("\n"):
        match = re.match(r"U\+([0-9A-F]+):\s*([^#\s]+)", line)
        if match:
            table[chr(int(match.group(1), 16))] = match.group(2).split(",")
    return table


def packed_entries(path):
    sys.path.insert(0, str(Path(__file__).resolve().parent / "dictionary"))
    import packed

    return packed.read(str(path))


def character_weights(path):
    data = path.read_bytes()
    weights = {}
    if data[:8] == b"MSDICT\0\0":
        for entry in packed_entries(path):
            if len(entry.text) == 1:
                weights[entry.text] = max(entry.weight, weights.get(entry.text, 0))
        return weights
    if data[:8] != b"MSIME_D1":
        sys.exit(f"{path}: neither an MSIME_D1 nor a packed dictionary")
    count = struct.unpack_from("<I", data, 12)[0]
    position = 16
    for _ in range(count):
        fields = []
        for _ in range(3):
            length = struct.unpack_from("<H", data, position)[0]
            fields.append(data[position + 2:position + 2 + length])
            position += 2 + length
        weight = struct.unpack_from("<i", data, position)[0]
        position += 4
        value = fields[2].decode("utf-8")
        if len(value) == 1:
            weights[value] = max(weight, weights.get(value, 0))
    return weights


def build_radicals(chaizi, readings, weights):
    rows = set()
    for line in chaizi.split("\n"):
        character, *splits = line.rstrip("\r").split("\t")
        for split in splits:
            components = split.split()
            if not components or not all(part in readings for part in components):
                continue
            code = "".join(toneless(readings[part][0]) for part in components)
            if LETTERS.fullmatch(code):
                rows.add((code, character))
    ordered = sorted(rows, key=lambda row: (-weights.get(row[1], 0), row[0], row[1]))
    return [f"{code}\t{ch}\t{weights.get(ch, 0)}\t{','.join(readings.get(ch, [])[:2])}" for code, ch in ordered]


def write(path, lines):
    with open(path, "w", encoding="utf-8", newline="\n") as handle:
        handle.write("\n".join(lines) + "\n")
    digest = hashlib.sha256(path.read_bytes()).hexdigest()
    print(f"{path.name}: {len(lines)} rows, {path.stat().st_size} bytes, sha256 {digest}")


def main():
    root = Path(__file__).resolve().parent.parent
    parser = argparse.ArgumentParser(description="生成符号编码表与拆字表")
    parser.add_argument("--cache", type=Path, required=True, help="上游原文件的缓存目录，缺的会下载")
    parser.add_argument("--out", type=Path, default=root / "app/src/main/assets/dict")
    shipped = root / "app/src/main/assets/dict"
    default = shipped / ("pinyin.msd" if (shipped / "pinyin.msd").is_file() else "pinyin.dict")
    parser.add_argument("--dictionary", type=Path, default=default)
    arguments = parser.parse_args()
    arguments.cache.mkdir(parents=True, exist_ok=True)

    def source(name):
        return fetch(name, arguments.cache)

    write(arguments.out / "symbol_codes.tsv",
          build_symbols(source("wanxiang_symbols.yaml"), source("symbol-names.tsv"), source("codex_sym.txt")))
    write(arguments.out / "radical.tsv",
          build_radicals(source("chaizi-jt.txt"), readings_by_character(source("pinyin.txt")),
                         character_weights(arguments.dictionary)))


if __name__ == "__main__":
    main()
