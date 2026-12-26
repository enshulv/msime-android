import unicodedata

import common
import packed


def plain(syllable):
    decomposed = unicodedata.normalize("NFD", syllable)
    out = []
    for char in decomposed:
        if char == "\u0308" and out and out[-1] == "u":
            out[-1] = "v"
        elif not unicodedata.combining(char):
            out.append(char)
    return "".join(out)


def readings(source):
    found = {}
    for line in common.data_lines(source):
        head, _, tail = line.partition(":")
        values = tail.split("#")[0].strip()
        if values:
            found[chr(int(head[2:], 16))] = list(dict.fromkeys(plain(v) for v in values.split(",")))
    return found


def records(decompositions, reading_lines, frequency):
    known = readings(reading_lines)
    found = {}
    for line in common.data_lines(decompositions):
        fields = line.split("\t")
        char = fields[0]
        for parts in fields[1:]:
            components = parts.split()
            if not components or any(c not in known for c in components):
                continue
            code = "".join(known[c][0] for c in components)
            if not (code.isascii() and code.isalpha()):
                continue
            note = " ".join(known.get(char, [])[:2]) or None
            found[code, char] = packed.Record(code, char, frequency.get(char, 0), note=note)
    return list(found.values())
