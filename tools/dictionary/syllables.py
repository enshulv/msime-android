import re

import radicals

READING = re.compile(r"([^\s()]+)\((\d+)\)")


def table(unihan_lines):
    totals = {}
    for line in unihan_lines:
        fields = line.split("\t")
        if len(fields) != 3:
            continue
        if fields[1] == "kHanyuPinlu":
            counted = READING.findall(fields[2])
        elif fields[1] == "kMandarin":
            counted = [(reading, 0) for reading in fields[2].split()]
        else:
            continue
        for reading, count in counted:
            key = radicals.plain(reading)
            if key.isascii() and key.isalpha() and key.islower():
                totals[key] = totals.get(key, 0) + int(count)
    return sorted((syllable, total or 1) for syllable, total in totals.items())
