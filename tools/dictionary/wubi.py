import common
import packed

STEP = 10


def _ordered_pairs(source):
    lines = list(source)
    if "[Data]" in lines:
        for line in lines[lines.index("[Data]") + 1:]:
            if line:
                code, text = line.split(" ", 1)
                yield code, text
        return
    for line in common.data_lines(lines):
        parts = line.split("\t")
        yield parts[1], parts[0]


def single_characters(source):
    lines = list(source)
    start = lines.index("...") + 1 if "..." in lines else 0
    rows = [line.split("\t") for line in common.data_lines(lines[start:])]
    singles = [row for row in rows if len(row[0]) == 1]
    singles.sort(key=lambda row: -int(row[2]))
    return ["%s\t%s" % (row[0], row[1]) for row in singles]


def records(ordered=(), weighted=(), pins=frozenset()):
    by_code = {}
    for source in ordered:
        for code, text in _ordered_pairs(source):
            by_code.setdefault(code, {})[text] = None
    found = {}
    for code, texts in by_code.items():
        for position, text in enumerate(texts):
            found[code, text] = (len(texts) - position) * STEP
    for source in weighted:
        for line in common.data_lines(source):
            parts = line.split("\t")
            text, code, weight = parts[0], parts[1], int(parts[2])
            if weight > found.get((code, text), -1):
                found[code, text] = weight
    return [
        packed.Record(code, text, weight, priority=0 if (code, text) in pins else 1)
        for (code, text), weight in found.items()
    ]
