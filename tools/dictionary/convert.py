#!/usr/bin/env python3
import argparse
import hashlib
import os
import struct
import sys

import packed

TABLES = {"pinyin": "pinyin", "english": "english", "wubi": "wubi86", "wubi98": "wubi98", "wubixsj": "wubixsj",
          "zhuyin": "zhuyin"}


def read_old(path):
    with open(path, "rb") as source:
        data = source.read()
    if data[:8] != b"MSIME_D1":
        raise ValueError("%s is not an MSIME_D1 dictionary" % path)
    offset = 16
    for _ in range(struct.unpack_from("<I", data, 12)[0]):
        fields = []
        for _ in range(3):
            (length,) = struct.unpack_from("<H", data, offset)
            offset += 2
            fields.append(data[offset:offset + length].decode("utf-8"))
            offset += length
        (weight,) = struct.unpack_from("<i", data, offset)
        offset += 4
        yield fields[0], fields[1], fields[2], weight


def records(rows):
    return [packed.Record(code, text, weight, aliases=(initials,) if initials else ())
            for code, initials, text, weight in rows]


def digest(entries, aliases):
    total = hashlib.sha256()
    for code, text, weight in entries:
        total.update(("%s\t%s\t%d\n" % (code, text, weight)).encode("utf-8"))
    for alias in sorted(aliases):
        total.update(("%s\t%s\n" % (alias, "\t".join(aliases[alias]))).encode("utf-8"))
    return total.hexdigest()


def old_digest(path):
    rows = sorted(read_old(path), key=lambda r: (r[0], -r[3], r[2]))
    aliases = {}
    for code, initials, text, weight in sorted(rows, key=lambda r: (r[1], -r[3], r[2])):
        if initials:
            aliases.setdefault(initials, []).append(text)
    return digest([(code, text, weight) for code, _, text, weight in rows], aliases)


def new_digest(path):
    entries = [(entry.code, entry.text, entry.weight) for entry in packed.read(path)]
    return digest(entries, packed.read_aliases(path))


def main():
    parser = argparse.ArgumentParser(description="Repack MSIME_D1 dictionaries without changing their content.")
    parser.add_argument("source", help="directory holding the .dict files")
    parser.add_argument("target", help="directory receiving the .msd files")
    args = parser.parse_args()
    os.makedirs(args.target, exist_ok=True)
    for source, target in TABLES.items():
        old = os.path.join(args.source, source + ".dict")
        new = os.path.join(args.target, target + ".msd")
        count = packed.write(new, records(read_old(old)))
        if old_digest(old) != new_digest(new):
            print("%s: content changed" % target)
            return 1
        print("%s: %d entries, %s" % (target, count, new_digest(new)))
    return 0


if __name__ == "__main__":
    sys.exit(main())
