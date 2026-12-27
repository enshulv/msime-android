import re
import tarfile

import common
import packed

CHINESE = re.compile(r"[\u3400-\u9fff]")
TAG = re.compile(r"^(?:\s*(?:\[[^\]]*\]|[a-z]+\.|&))+\s*")
PARENTHESIS = re.compile(r"[（(【\[<《][^）)】\]>》]*[）)】\]>》]")
SEPARATOR = re.compile(r"[,，;；、]")
ORDINARY_WORD = re.compile(r"[A-Za-z][a-z]+(?:[ -][A-Za-z][a-z]*)*\Z")
ABBREVIATION_LINE = re.compile(r"^\s*abbr\.")
LOANWORDS_AND_SLANG = frozenset(
    "ab ain chez ciao coup coupla cum damn damndest dei dum en hatful luv magnum mein mth nix qua readymade "
    "ta thankyou vann viz jk bonjour merci sheila "
    "nigger nigga negro chink gook spic kike coon wog paki faggot fag dyke retard spastic mongol cripple whore slut".split()
)
LEAST_COMMON_RANK = 20000


def counts(source):
    found = {}
    for line in common.data_lines(source):
        parts = line.split()
        if len(parts) == 2:
            found[parts[0]] = int(parts[1])
    return found


def _listed(source):
    for line in common.data_lines(source):
        tokens = line.split()
        if len(tokens) > 1 and tokens[-1].isdigit():
            tokens.pop()
        if tokens:
            yield tokens[-1].lower(), " ".join(tokens[:-1] or tokens)


def _custom(source):
    for line in common.data_lines(source):
        parts = line.split("\t")
        yield parts[0].lower(), parts[1]


def codes(word_lists):
    return {code for source in word_lists for code, display in _listed(source) if code.isascii() and display.isascii()}


def records(word_lists, count_lines, custom=(), pins=frozenset()):
    frequency = counts(count_lines)
    pairs = set()
    for source in word_lists:
        pairs.update(_listed(source))
    pairs.update(_custom(custom))
    return [
        packed.Record(
            code,
            display,
            frequency.get(code, 0),
            priority=0 if (code, display) in pins else 1 if display == code else 2,
        )
        for code, display in pairs
        if code.isascii() and display.isascii()
    ]


SCOWL_SPELLINGS = ("english", "american", "british")
SCOWL_MAX_LEVEL = 70


def scowl_words(path):
    found = set()
    with tarfile.open(path, "r:gz") as archive:
        for member in archive:
            directory, _, name = member.name.rpartition("/")
            stem, _, level = name.partition(".")
            if not directory.endswith("/final") or not level.isdigit() or int(level) > SCOWL_MAX_LEVEL:
                continue
            if stem.split("-")[0] in SCOWL_SPELLINGS:
                found.update(archive.extractfile(member).read().decode("latin-1").split())
    return found


def marked_words(rows):
    found = set()
    for row in rows:
        ranked = any((row.get(column) or "0") != "0" for column in ("frq", "bnc", "oxford", "collins"))
        if (ranked or row.get("tag")) and row["word"].isascii():
            found.add(row["word"].lower())
    return found


def phrases(source):
    rows = []
    for line in common.data_lines(source):
        phrase, _, gloss = line.partition("\t")
        code = "".join(c for c in phrase.lower() if "a" <= c <= "z")
        if code:
            rows.append((phrase.lower(), phrase, code, gloss or None))
    rows.sort()
    found = {}
    for position, (_, phrase, code, gloss) in enumerate(rows):
        found.setdefault((code, phrase), packed.Record(code, phrase, len(rows) - position, note=gloss))
    return list(found.values())


VOWELS = {
    "AA": "ɑ", "AE": "æ", "AH": "ʌ", "AO": "ɔ", "AW": "aʊ", "AY": "aɪ", "EH": "ɛ", "ER": "ɝ",
    "EY": "eɪ", "IH": "ɪ", "IY": "i", "OW": "oʊ", "OY": "ɔɪ", "UH": "ʊ", "UW": "u",
}
UNSTRESSED = {"AH": "ə", "ER": "ɚ"}
CONSONANTS = {
    "B": "b", "CH": "tʃ", "D": "d", "DH": "ð", "F": "f", "G": "ɡ", "HH": "h", "JH": "dʒ", "K": "k", "L": "l",
    "M": "m", "N": "n", "NG": "ŋ", "P": "p", "R": "r", "S": "s", "SH": "ʃ", "T": "t", "TH": "θ", "V": "v",
    "W": "w", "Y": "j", "Z": "z", "ZH": "ʒ",
}
MARKS = {"1": "ˈ", "2": "ˌ"}


def _legal_onset(cluster):
    if len(cluster) <= 1:
        return cluster != ("NG",)
    if cluster[0] == "S" and cluster[1] in ("P", "T", "K", "M", "N", "L", "W"):
        return len(cluster) == 2 or (cluster[1] in "PTK" and len(cluster) == 3 and cluster[2] in ("R", "L", "W", "Y"))
    if len(cluster) != 2:
        return False
    first, second = cluster
    if second in ("Y", "W"):
        return first != "NG"
    if second == "R":
        return first in ("P", "B", "T", "D", "K", "G", "F", "TH", "SH")
    return second == "L" and first in ("P", "B", "K", "G", "F")


def ipa(phones):
    nuclei = [i for i, phone in enumerate(phones) if phone[:2] in VOWELS]
    marks = {}
    if len(nuclei) > 1:
        previous = -1
        for nucleus in nuclei:
            stress = phones[nucleus][2:]
            if stress in MARKS:
                start = previous + 1
                while start < nucleus and previous >= 0 and not _legal_onset(tuple(phones[start:nucleus])):
                    start += 1
                marks[start] = MARKS[stress]
            previous = nucleus
    out = []
    for i, phone in enumerate(phones):
        out.append(marks.get(i, ""))
        base = phone[:2]
        if base in VOWELS:
            out.append(UNSTRESSED.get(base, VOWELS[base]) if phone.endswith("0") else VOWELS[base])
        else:
            out.append(CONSONANTS[phone])
    return "".join(out)


def phonetics(source, words):
    found = []
    for line in source:
        tokens = line.split("#")[0].split()
        if len(tokens) > 1 and tokens[0] in words:
            found.append(packed.Record(tokens[0], ipa(tokens[1:]), 0))
    return found


def _meanings(translation):
    for line in translation.split("\\n"):
        if line.startswith("[网络]"):
            continue
        for part in SEPARATOR.split(PARENTHESIS.sub("", TAG.sub("", line))):
            term = TAG.sub("", part).strip()
            if term and CHINESE.search(term):
                yield term


def glosses(rows, words):
    found = {}
    for row in rows:
        word = row["word"].lower()
        if word not in words or (word in found and row["word"] != word):
            continue
        terms = list(dict.fromkeys(_meanings(row["translation"])))[:2]
        if terms:
            found[word] = "；".join(terms)
    return [packed.Record(word, gloss, 0) for word, gloss in found.items()]


def override_glosses(records, custom):
    replaced = dict(line.split("\t", 1) for line in common.data_lines(custom) if "\t" in line)
    kept = [r for r in records if r.code not in replaced]
    return kept + [packed.Record(word, gloss, 0) for word, gloss in replaced.items()]


def chinese_glosses(rows, chinese_words, per_word=2):
    found = {}
    for row in rows:
        ranks = [int(row[k]) for k in ("frq", "bnc") if (row.get(k) or "0") != "0"]
        word = row["word"]
        if not ranks or min(ranks) > LEAST_COMMON_RANK or not _stands_for_chinese(word, row.get("exchange")):
            continue
        for number, line in enumerate(row["translation"].split("\\n")):
            if ABBREVIATION_LINE.match(line):
                continue
            term = next(_meanings(line), None)
            if term and term in chinese_words:
                key = (number, min(ranks), word)
                best = found.setdefault(term, {})
                best[word] = min(key, best.get(word, key))
    result = []
    for term, candidates in found.items():
        for rank, key in enumerate(sorted(candidates.values())[:per_word]):
            result.append(packed.Record(term, key[2], per_word - rank))
    return result


def _stands_for_chinese(word, exchange):
    return bool(ORDINARY_WORD.match(word)) and word.lower() not in LOANWORDS_AND_SLANG and "0:" not in (exchange or "")


def _pairs(source, chinese_words):
    found = {}
    for line in common.data_lines(source):
        parts = line.split("\t")
        if len(parts) == 2 and parts[0] in chinese_words and parts[1]:
            found.setdefault(parts[0], parts[1])
    return found


def extend_chinese_glosses(records, machine, chinese_words, custom=()):
    replaced = _pairs(custom, chinese_words)
    covered = {r.code for r in records} | set(replaced)
    kept = [r for r in records if r.code not in replaced]
    kept += [packed.Record(code, text, 1) for code, text in replaced.items()]
    kept += [packed.Record(code, text, 1) for code, text in _pairs(machine, chinese_words).items() if code not in covered]
    return kept
