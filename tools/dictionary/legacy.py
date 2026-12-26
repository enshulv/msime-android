import struct

import packed
import pinyin

MAGIC = b"MSIME_D1"


def read(path):
    with open(path, "rb") as source:
        data = source.read()
    if data[:8] != MAGIC:
        raise ValueError("%s is not an MSIME_D1 dictionary" % path)
    _, count = struct.unpack_from("<II", data, 8)
    offset = 16
    for _ in range(count):
        fields = []
        for _ in range(3):
            (length,) = struct.unpack_from("<H", data, offset)
            offset += 2
            fields.append(data[offset:offset + length].decode("utf-8"))
            offset += length
        (weight,) = struct.unpack_from("<i", data, offset)
        offset += 4
        yield packed.Entry(fields[0], fields[2], weight, 0, None)


def write(path, entries, version=1, with_initials=True):
    rows = sorted(entries, key=lambda e: (e.code.encode(), -e.weight, e.text.encode()))
    with open(path, "wb") as out:
        out.write(MAGIC + struct.pack("<II", version, len(rows)))
        for e in rows:
            initials = pinyin.initials(e.code) if with_initials else ""
            for field in (e.code, initials, e.text):
                raw = field.encode("utf-8")
                out.write(struct.pack("<H", len(raw)) + raw)
            out.write(struct.pack("<i", max(-2147483647, min(2147483647, e.weight))))
