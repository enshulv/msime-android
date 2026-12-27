import common
import packed

NASALS = {"m": "me", "n": "en", "ng": "eng"}


def has_latin_letter(word):
    return any(char.isascii() and char.isalpha() for char in word)


def weights(*sources):
    found = {}
    for source in sources:
        for line in common.data_lines(source):
            parts = line.split("\t")
            if len(parts) != 3:
                raise ValueError("expected word, pinyin, weight: %r" % line)
            word, code, weight = parts[0], parts[1], int(parts[2])
            if has_latin_letter(word):
                continue
            readings = [code]
            syllables = code.split("'")
            if any(s in NASALS for s in syllables):
                readings.append("'".join(NASALS.get(s, s) for s in syllables))
            for reading in readings:
                if weight > found.get((reading, word), -1):
                    found[reading, word] = weight
    return found


def initials(code):
    return "".join(s[0] for s in code.split("'") if s)


def chosen(*sources, weight_above=None, keep=frozenset()):
    return {
        key: weight
        for key, weight in weights(*sources).items()
        if weight_above is None or weight > weight_above or key in keep
    }


def records(*sources, pins=frozenset(), initial_pins=frozenset(), weight_above=None, keep=frozenset()):
    return [
        packed.Record(
            code,
            word,
            weight,
            aliases=(initials(code),),
            priority=0 if (code, word) in pins else 1,
            alias_priority=0 if (initials(code), word) in initial_pins else 1,
        )
        for (code, word), weight in chosen(*sources, weight_above=weight_above, keep=keep).items()
    ]
