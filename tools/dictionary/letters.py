import re
import unicodedata

import common
import packed

TONES = "\u0300\u0301\u0304\u030c"
PROVINCES = "京津沪渝冀豫云辽黑湘皖鲁新苏浙赣鄂桂甘晋蒙陕吉闽贵粤青藏川宁琼"
LETTER_WORD = re.compile(r"(?=.*[A-Za-z])(?=.*[\u4e00-\u9fff])[A-Za-z\u4e00-\u9fff]{1,32}")
PLATE = re.compile("[%s][A-Z]" % PROVINCES)


def _plain(segment):
    decomposed = unicodedata.normalize("NFD", segment.lower())
    toneless = "".join(c for c in decomposed if c not in TONES).replace("u\u0308", "v")
    return unicodedata.normalize("NFC", toneless)


def _syllables(word, reading):
    segments = [_plain(s) for s in reading.split("'")]
    units = []
    for token in re.findall(r"[A-Za-z]+|[\u4e00-\u9fff]", word):
        if not segments:
            return None
        if token.isascii():
            spelled = ""
            while segments and len(spelled) < len(token):
                spelled += segments.pop(0)
            if spelled != token.lower():
                return None
            units.extend(spelled)
        else:
            units.append(segments.pop(0))
    return units if not segments and all(u.isascii() and u.isalpha() for u in units) else None


def _entries(source):
    lines = list(source)
    start = lines.index("...") + 1 if "..." in lines else 0
    for line in common.data_lines(lines[start:]):
        parts = line.split("\t")
        if len(parts) >= 2:
            yield parts[0], parts[1], int(parts[2]) if len(parts) > 2 else 0


def records(source):
    rows = []
    for word, reading, weight in _entries(source):
        if not LETTER_WORD.fullmatch(word):
            continue
        units = _syllables(word, reading)
        if units:
            rows.append((-weight, len(rows), word, units))
    rows.sort()
    found = {}
    for rank, (_, _, word, units) in enumerate(rows):
        code = "".join(units)
        found.setdefault(
            (code, word),
            packed.Record(code, word, len(rows) - rank, flags=1 if PLATE.fullmatch(word) else 0, note="'".join(units)),
        )
    return list(found.values())
