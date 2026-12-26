import struct
import sys
import zlib
from array import array
from collections import namedtuple

MAGIC = b"MSDICT\0\0"
VERSION = 1
HEADER = struct.Struct("<8sIIIIIIBBBBIQII")
SECTION = struct.Struct("<IIQQ")
CRC_OFFSET = 52
BLOCK_KEYS = 16
BLOCK_TEXTS = 16
FANOUT = 64
TEXT_WIDTH = 3
ID_WIDTH = 3

FLAG_HAS_FLAGS = 1
FLAG_HAS_NOTES = 2
FLAG_HAS_ALIASES = 4

WEIGHTS = 1
ENTRIES = 2
KEY_BLOCKS = 3
KEY_DATA = 4
KEY_MAX = 5
TEXT_BLOCKS = 6
TEXT_DATA = 7
REVERSE = 8
ALIAS_BLOCKS = 9
ALIAS_DATA = 10
ALIAS_POSTINGS = 11

Record = namedtuple("Record", "code text weight flags note aliases priority alias_priority", defaults=(0, None, (), 1, 1))
Entry = namedtuple("Entry", "code text weight flags note")


def _varint(value):
    out = bytearray()
    while value >= 0x80:
        out.append((value & 0x7F) | 0x80)
        value >>= 7
    out.append(value)
    return out


def _read_varint(data, offset):
    shift = 0
    value = 0
    while True:
        byte = data[offset]
        offset += 1
        value |= (byte & 0x7F) << shift
        if byte < 0x80:
            return value, offset
        shift += 7


def _shared_prefix(a, b):
    limit = min(len(a), len(b))
    n = 0
    while n < limit and a[n] == b[n]:
        n += 1
    return n


def _u32_array(values):
    data = array("I", values)
    if sys.byteorder == "big":
        data.byteswap()
    return data.tobytes()


def _u24_array(values):
    wide = _u32_array(values)
    out = bytearray(len(wide) // 4 * 3)
    for i in range(3):
        out[i::3] = wide[i::4]
    return bytes(out)


def _key_index(keys_with_counts):
    blocks = bytearray()
    data = bytearray()
    previous = b""
    first = 0
    number = 0
    for key, count in keys_with_counts:
        if number % BLOCK_KEYS == 0:
            blocks += struct.pack("<II", len(data), first)
            previous = b""
        shared = _shared_prefix(previous, key)
        data += _varint(shared)
        data += _varint(len(key) - shared)
        data += key[shared:]
        data += _varint(count)
        previous = key
        first += count
        number += 1
    blocks += struct.pack("<II", len(data), first)
    return bytes(blocks), bytes(data), number


def _text_pool(texts):
    blocks = []
    data = bytearray()
    previous = b""
    for number, text in enumerate(texts):
        raw = text.encode("utf-8")
        if number % BLOCK_TEXTS == 0:
            blocks.append(len(data))
            previous = b""
        shared = _shared_prefix(previous, raw)
        data += _varint(shared)
        data += _varint(len(raw) - shared)
        data += raw[shared:]
        previous = raw
    blocks.append(len(data))
    return _u32_array(blocks), bytes(data)


def _max_levels(block_maximums):
    levels = list(block_maximums)
    current = block_maximums
    while len(current) > FANOUT:
        current = [max(current[i:i + FANOUT]) for i in range(0, len(current), FANOUT)]
        levels.extend(current)
    return _u32_array(levels)


def write(path, records):
    records = sorted(records, key=lambda r: (r.code, r.priority, -r.weight, r.text))
    count = len(records)
    if count >= 1 << 24:
        raise ValueError("too many entries: %d" % count)

    texts = {r.text for r in records}
    texts.update(r.note for r in records if r.note is not None)
    texts = sorted(texts)
    if len(texts) >= (1 << 24) - 1:
        raise ValueError("too many texts: %d" % len(texts))
    text_ids = {text: i for i, text in enumerate(texts)}

    weights = sorted({r.weight for r in records})
    weight_ids = {weight: i for i, weight in enumerate(weights)}
    weight_width = 2 if len(weights) <= 1 << 16 else 4

    has_flags = any(r.flags for r in records)
    has_notes = any(r.note is not None for r in records)

    entries = bytearray()
    keys = []
    block_maximums = []
    previous_code = None
    seen = set()
    for r in records:
        if r.code != previous_code:
            keys.append([r.code.encode("utf-8"), 0])
            previous_code = r.code
            seen = set()
            if (len(keys) - 1) % BLOCK_KEYS == 0:
                block_maximums.append(0)
        if r.text in seen:
            raise ValueError("duplicate entry %r %r" % (r.code, r.text))
        seen.add(r.text)
        keys[-1][1] += 1
        weight_id = weight_ids[r.weight]
        if weight_id > block_maximums[-1]:
            block_maximums[-1] = weight_id
        entries += text_ids[r.text].to_bytes(TEXT_WIDTH, "little")
        entries += weight_id.to_bytes(weight_width, "little")
        if has_flags:
            entries.append(r.flags)
        if has_notes:
            note_id = 0 if r.note is None else text_ids[r.note] + 1
            entries += note_id.to_bytes(TEXT_WIDTH, "little")

    key_blocks, key_data, key_count = _key_index(keys)
    text_blocks, text_data = _text_pool(texts)
    reverse = sorted(range(count), key=lambda i: text_ids[records[i].text])

    sections = [
        (WEIGHTS, struct.pack("<%dq" % len(weights), *weights)),
        (ENTRIES, bytes(entries)),
        (KEY_BLOCKS, key_blocks),
        (KEY_DATA, key_data),
        (KEY_MAX, _max_levels(block_maximums)),
        (TEXT_BLOCKS, text_blocks),
        (TEXT_DATA, text_data),
        (REVERSE, _u24_array(reverse)),
    ]

    aliases = []
    for index, r in enumerate(records):
        for alias in r.aliases:
            aliases.append((alias, r.alias_priority, -r.weight, r.text, index))
    aliases.sort()
    alias_keys = []
    previous_alias = None
    for alias, *_ in aliases:
        if alias != previous_alias:
            alias_keys.append([alias.encode("utf-8"), 0])
            previous_alias = alias
        alias_keys[-1][1] += 1
    alias_key_count = len(alias_keys)
    if aliases:
        alias_blocks, alias_data, _ = _key_index(alias_keys)
        sections += [
            (ALIAS_BLOCKS, alias_blocks),
            (ALIAS_DATA, alias_data),
            (ALIAS_POSTINGS, _u24_array([a[-1] for a in aliases])),
        ]

    flags = (
        (FLAG_HAS_FLAGS if has_flags else 0)
        | (FLAG_HAS_NOTES if has_notes else 0)
        | (FLAG_HAS_ALIASES if aliases else 0)
    )
    offset = HEADER.size + SECTION.size * len(sections)
    table = bytearray()
    body = bytearray()
    for section_id, payload in sections:
        padding = -offset % 8
        body += b"\0" * padding
        offset += padding
        table += SECTION.pack(section_id, 0, offset, len(payload))
        body += payload
        offset += len(payload)

    def header(crc):
        return HEADER.pack(
            MAGIC, VERSION, flags, count, key_count, len(texts), alias_key_count,
            weight_width, TEXT_WIDTH, BLOCK_KEYS, 0, len(weights), offset, len(sections), crc,
        )

    crc = zlib.crc32(header(0))
    crc = zlib.crc32(table, crc)
    crc = zlib.crc32(body, crc)
    with open(path, "wb") as out:
        out.write(header(crc))
        out.write(table)
        out.write(body)
    return count


def entry_count(path):
    with open(path, "rb") as source:
        head = source.read(HEADER.size)
    if len(head) < HEADER.size or head[:8] != MAGIC:
        raise ValueError("%s is not a packed dictionary" % path)
    return HEADER.unpack(head)[3]


def read(path):
    with open(path, "rb") as source:
        data = source.read()
    head = HEADER.unpack_from(data)
    magic, version, flags, count, key_count, text_count = head[:6]
    weight_width, weight_count, section_count = head[7], head[11], head[13]
    if magic != MAGIC or version != VERSION:
        raise ValueError("%s is not a version %d packed dictionary" % (path, VERSION))
    sections = {}
    for i in range(section_count):
        section_id, _, offset, length = SECTION.unpack_from(data, HEADER.size + i * SECTION.size)
        sections[section_id] = data[offset:offset + length]

    weights = struct.unpack("<%dq" % weight_count, sections[WEIGHTS])
    texts = []
    pool = sections[TEXT_DATA]
    offset = 0
    previous = b""
    for number in range(text_count):
        if number % BLOCK_TEXTS == 0:
            previous = b""
        shared, offset = _read_varint(pool, offset)
        length, offset = _read_varint(pool, offset)
        previous = previous[:shared] + pool[offset:offset + length]
        offset += length
        texts.append(previous.decode("utf-8"))

    raw = sections[ENTRIES]
    stride = TEXT_WIDTH + weight_width + (1 if flags & FLAG_HAS_FLAGS else 0)
    stride += TEXT_WIDTH if flags & FLAG_HAS_NOTES else 0
    keys = sections[KEY_DATA]
    offset = 0
    previous = b""
    index = 0
    for number in range(key_count):
        if number % BLOCK_KEYS == 0:
            previous = b""
        shared, offset = _read_varint(keys, offset)
        length, offset = _read_varint(keys, offset)
        previous = previous[:shared] + keys[offset:offset + length]
        offset += length
        members, offset = _read_varint(keys, offset)
        code = previous.decode("utf-8")
        for _ in range(members):
            position = index * stride
            text_id = int.from_bytes(raw[position:position + TEXT_WIDTH], "little")
            position += TEXT_WIDTH
            weight_id = int.from_bytes(raw[position:position + weight_width], "little")
            position += weight_width
            flag = 0
            if flags & FLAG_HAS_FLAGS:
                flag = raw[position]
                position += 1
            note = None
            if flags & FLAG_HAS_NOTES:
                note_id = int.from_bytes(raw[position:position + TEXT_WIDTH], "little")
                note = texts[note_id - 1] if note_id else None
            yield Entry(code, texts[text_id], weights[weight_id], flag, note)
            index += 1


def read_aliases(path):
    with open(path, "rb") as source:
        data = source.read()
    head = HEADER.unpack_from(data)
    if not head[2] & FLAG_HAS_ALIASES:
        return {}
    alias_key_count, section_count = head[6], head[13]
    sections = {}
    for i in range(section_count):
        section_id, _, offset, length = SECTION.unpack_from(data, HEADER.size + i * SECTION.size)
        sections[section_id] = data[offset:offset + length]
    texts = [entry.text for entry in read(path)]
    keys, postings = sections[ALIAS_DATA], sections[ALIAS_POSTINGS]
    found = {}
    offset = position = 0
    previous = b""
    for number in range(alias_key_count):
        if number % BLOCK_KEYS == 0:
            previous = b""
        shared, offset = _read_varint(keys, offset)
        length, offset = _read_varint(keys, offset)
        previous = previous[:shared] + keys[offset:offset + length]
        offset += length
        members, offset = _read_varint(keys, offset)
        indexes = [int.from_bytes(postings[i * ID_WIDTH:(i + 1) * ID_WIDTH], "little") for i in range(position, position + members)]
        found[previous.decode("utf-8")] = [texts[i] for i in indexes]
        position += members
    return found
