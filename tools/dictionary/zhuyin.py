import packed


def _rows(table):
    for line in table:
        if not line or line.startswith(("#", "dc:")):
            continue
        parts = line.split(",")
        if len(parts) < 3:
            raise ValueError("expected word, count, reading: %r" % line)
        yield " ".join(parts[2].split()), parts[0], int(parts[1])


def records(counted, uncounted, occurrences, pins=frozenset()):
    counts = {}
    for line in occurrences:
        parts = line.split()
        if len(parts) == 2 and not line.startswith("#"):
            counts[parts[0]] = int(parts[1])
    found = {}
    for table in counted:
        for code, text, weight in _rows(table):
            if weight > found.get((code, text), -1):
                found[code, text] = weight
    for table in uncounted:
        for code, text, weight in _rows(table):
            if (code, text) not in found:
                found[code, text] = weight or counts.get(text, 0)
    return [
        packed.Record(code, text, weight, priority=0 if (code, text) in pins else 1)
        for (code, text), weight in found.items()
    ]
