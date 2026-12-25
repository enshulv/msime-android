#!/usr/bin/env python3
import argparse
import array
import hashlib
import re
import struct
import sys
import urllib.request
from pathlib import Path

COMMIT = "9fbd649bea4c5e99cd8ad5e487213b26a953a376"
UPSTREAM = f"https://raw.githubusercontent.com/google/mozc/{COMMIT}/"
DICTIONARY_DIR = "src/data/dictionary_oss/"
SOURCES = {
    "LICENSE": "44cdd923b91ea9199293abecc2762c70c87dbf1e581c027a94c416368d1a648c",
    "README.txt": "6b1de66bc6fa30e0b45dc45b8c8f6c57bd78aff923c261a3efffac8eb86f7bac",
    "connection_single_column.txt": "68823a1f6617372ccb89afdbcb334d7a0bcfa82c9c5dda03fc1f80f1cab5c48e",
    "dictionary00.txt": "9e07ce292932c4fff327ed8cb06274c09acca556bd8bdf7c7ef1f6173eae3b61",
    "dictionary01.txt": "836fd5fd8399510de0d8ef7b33be913cca6bbaee7b712cc8045fba03f4c75a89",
    "dictionary02.txt": "93943858d0cfd092b849a78def6901eaf228177e1ac5663544e865a3a1e45a9e",
    "dictionary03.txt": "cb9f1b0b4a7550d682d86244a021cd17e0b15366328819e69135b5f183a1a24b",
    "dictionary04.txt": "9fdc4e3948d03463de13ab5782adffbc11dd06e934cb80138c5920029cd3d2f6",
    "dictionary05.txt": "199e3b0f050b691823ae7ba943090d437f51af6436b27c5f3dc69cafa12000e4",
    "dictionary06.txt": "b95b14f7770ae2a824bc8e9fad8b03c1bc45c504f93a36554b8b56daa0368d2a",
    "dictionary07.txt": "7f53649b529d4c8c495d3a8dd9c4d489dfe7696080f7423107ff01331174be48",
    "dictionary08.txt": "50a31bb5fc1646721b00be371a5695dffab1292bda143e1e59cc70cbbdd8643f",
    "dictionary09.txt": "4e5fcd4cbfbf11395166a37b506f547fc54d20edc0884f5184ecd3fc705f0d9a",
    "dictionary_filter.tsv": "802f2c76516bf1bbb30cd501cc343abf59aa179d3f98917297d961fb9921a2fb",
    "id.def": "07a05a268c3783b7e02b36e4aa591555a2dd19a1f3c93891576740761c154f2d",
}
MAGIC = b"MSJPDIC1"
VERSION = 1
HEADER_SIZE = 88
COMMON_PER_CHARACTER = 256
AUXILIARY_CLASS = "助動詞"


def digest(path):
    value = hashlib.sha256()
    with open(path, "rb") as handle:
        for block in iter(lambda: handle.read(1 << 20), b""):
            value.update(block)
    return value.hexdigest()


def fetch(directory):
    directory.mkdir(parents=True, exist_ok=True)
    for name, expected in SOURCES.items():
        path = directory / name
        if not path.exists() or digest(path) != expected:
            remote = name if name == "LICENSE" else DICTIONARY_DIR + name
            with urllib.request.urlopen(UPSTREAM + remote, timeout=120) as response:
                path.write_bytes(response.read())
        if digest(path) != expected:
            raise SystemExit(f"{name}: SHA-256 does not match Mozc {COMMIT}")


def verify(directory):
    for name, expected in SOURCES.items():
        path = directory / name
        if not path.exists() or digest(path) != expected:
            raise SystemExit(f"{name}: missing or not the pinned Mozc {COMMIT} file")


def read_lines(path):
    with open(path, encoding="utf-8") as handle:
        for line in handle:
            yield line.rstrip("\n\r")


def load_filters(directory):
    path = directory / "dictionary_filter.tsv"
    if not path.exists():
        return []
    rows = (line.split("\t") for line in read_lines(path) if line and not line.startswith("#"))
    return [(re.compile(row[0]), re.compile(row[1])) for row in rows if len(row) >= 2]


def load_entries(directory):
    filters = load_filters(directory)
    entries = {}
    for path in sorted(directory.glob("dictionary[0-9][0-9].txt")):
        for line in read_lines(path):
            fields = line.split("\t")
            if len(fields) < 5:
                continue
            reading, left, right, cost, surface = fields[:5]
            if any(key.fullmatch(reading) and value.fullmatch(surface) for key, value in filters):
                continue
            entries.setdefault(reading, []).append((int(cost), surface, int(left), int(right)))
    return entries


def load_matrix(directory):
    lines = read_lines(directory / "connection_single_column.txt")
    classes = int(next(lines))
    matrix = array.array("h", (int(line) for line in lines if line))
    if len(matrix) != classes * classes:
        raise SystemExit("connection matrix does not match its class count")
    if sys.byteorder == "big":
        matrix.byteswap()
    return classes, matrix


def auxiliary_classes(directory):
    found = set()
    for line in read_lines(directory / "id.def"):
        number, _, name = line.partition(" ")
        if name.split(",")[0] == AUXILIARY_CLASS:
            found.add(int(number))
    return found


class Strings:
    def __init__(self):
        self.data = bytearray()
        self.offsets = {}

    def add(self, text):
        encoded = text.encode("utf-8")
        if encoded not in self.offsets:
            self.offsets[encoded] = len(self.data)
            self.data += encoded
        return self.offsets[encoded], len(encoded)


def build(directory, output):
    entries = load_entries(directory)
    classes, matrix = load_matrix(directory)
    auxiliary = auxiliary_classes(directory)
    strings = Strings()
    readings, records = bytearray(), bytearray()
    common, auxiliaries = {}, []
    total = 0
    for index, reading in enumerate(sorted(entries, key=lambda text: text.encode("utf-8"))):
        words = sorted(entries[reading])[:0xFFFF]
        offset, length = strings.add(reading)
        readings += struct.pack("<IHHI", offset, length, len(words), total)
        total += len(words)
        for nth, (cost, surface, left, right) in enumerate(words):
            offset, length = strings.add(surface)
            records += struct.pack("<IHHHh", offset, length, left, right, cost)
            common.setdefault(reading[0], []).append((cost, index, nth))
            if left in auxiliary:
                auxiliaries.append((cost, index, nth))
    groups, references = bytearray(), bytearray()
    listed = 0
    for character in sorted(common):
        best = sorted(common[character])[:COMMON_PER_CHARACTER]
        groups += struct.pack("<III", ord(character), listed, len(best))
        listed += len(best)
        for _, index, nth in best:
            references += struct.pack("<II", index, nth)
    helpers = b"".join(struct.pack("<II", index, nth) for _, index, nth in sorted(auxiliaries))
    notice = b"".join(
        (directory / name).read_bytes() + b"\n" for name in ("LICENSE", "README.txt") if (directory / name).exists()
    )
    sections = (
        (matrix.tobytes(), len(matrix)),
        (bytes(readings), len(entries)),
        (bytes(records), total),
        (bytes(strings.data), len(strings.data)),
        (bytes(groups), len(common)),
        (bytes(references), listed),
        (helpers, len(auxiliaries)),
        (notice, len(notice)),
    )
    table, offset = bytearray(), HEADER_SIZE
    for data, count in sections:
        table += struct.pack("<II", offset, count)
        offset += len(data)
    header = MAGIC + struct.pack("<III", VERSION, offset, classes) + table
    output.parent.mkdir(parents=True, exist_ok=True)
    partial = output.with_name(output.name + ".part")
    with open(partial, "wb") as handle:
        handle.write(header.ljust(HEADER_SIZE, b"\0"))
        for data, _ in sections:
            handle.write(data)
    partial.replace(output)
    return total, len(entries)


def main():
    parser = argparse.ArgumentParser()
    commands = parser.add_subparsers(dest="command", required=True)
    commands.add_parser("fetch").add_argument("source", type=Path)
    build_command = commands.add_parser("build")
    build_command.add_argument("source", type=Path)
    build_command.add_argument("output", type=Path)
    build_command.add_argument("--pinned", action="store_true")
    args = parser.parse_args()
    if args.command == "fetch":
        fetch(args.source)
        return 0
    if args.pinned:
        verify(args.source)
    total, readings = build(args.source, args.output)
    print(f"{args.output}: {total} entries, {readings} readings, {args.output.stat().st_size} bytes, "
          f"sha256 {digest(args.output)}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
