import functools
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.dirname(os.path.dirname(HERE))
TABLES = os.path.join(REPO, "engine", "src", "shuangpin", "tables.cpp")
PAIR = re.compile(r'\{"([^"]*)",\s*"([^"]*)"\}')
INITIAL_LETTERS = "bpmfdtnlgkhjqxrzcsyw"


def table_source():
    with open(TABLES, encoding="utf-8") as source:
        return source.read()


def groups(text):
    depth, start, found = 0, 0, []
    for at, ch in enumerate(text):
        if ch == "{":
            depth += 1
            if depth == 2:
                start = at
        elif ch == "}":
            depth -= 1
            if depth == 1:
                found.append(text[start:at + 1])
            elif depth == 0:
                return found
    return found


def engine_scheme_count():
    return int(re.search(r"int shuangpin_scheme_count\(\)\s*\{\s*return (\d+);", table_source()).group(1))


@functools.lru_cache(maxsize=None)
def shuangpin_profiles():
    source = table_source().split("switch (scheme)")[0]
    by_variable, profiles = {}, {}
    for block in source.split("static const ShuangpinProfile ")[1:]:
        variable = re.match(r"\w+", block).group(0)
        base = re.search(r"ShuangpinProfile p = (\w+);", block)
        if base:
            name = re.search(r'p\.name = "(\w+)";', block).group(1)
            profile = {part: dict(table) for part, table in by_variable[base.group(1)].items()}
            for part, key, value in re.findall(r'p\.(initials|finals|zero)\["(\w+)"\] = "([^"]*)";', block):
                profile[part][key] = value
        else:
            name = re.search(r'\{\s*"(\w+)",', block).group(1)
            initials, finals, zero = (dict(PAIR.findall(part)) for part in groups(block[block.index("{"):]))
            profile = dict(initials=initials, finals=finals, zero=zero)
        by_variable[variable] = profiles[name] = profile
    if len(profiles) != engine_scheme_count():
        raise ValueError(f"{TABLES} 读出 {len(profiles)} 套双拼，引擎报 {engine_scheme_count()} 套")
    return profiles


def encode(syllable, profile):
    if syllable in profile["zero"]:
        return profile["zero"][syllable]
    if syllable[:2] in ("zh", "ch", "sh"):
        initial = syllable[:2]
    else:
        initial = syllable[0] if syllable[0] in INITIAL_LETTERS else ""
    final = syllable[len(initial):] or "i"
    finals = profile["finals"]
    key = finals.get(final) or finals.get({"ve": "ue", "ue": "ve"}.get(final, final))
    if not key:
        raise ValueError(f"这套双拼打不出音节 {syllable}")
    return profile["initials"].get(initial, initial) + key


NINE = {c: d for d, letters in zip("23456789", ("abc", "def", "ghi", "jkl", "mno", "pqrs", "tuv", "wxyz"))
        for c in letters}
FOURTEEN = "qw er ty ui op as df gh jk l zx cv bn m".split()
EIGHTEEN = "q we rt y u io p a sd fg h jk l z xc v bn m".split()
WUBI = ("wubi86", "wubi98", "wubixsj")


@functools.lru_cache(maxsize=None)
def wubi_codes(version):
    sys.path.insert(0, os.path.join(REPO, "tools", "dictionary"))
    import packed
    best = {}
    for entry in packed.read(os.path.join(REPO, "app", "src", "main", "assets", "dict", f"{version}.msd")):
        if len(entry.text) == 1:
            old = best.get(entry.text)
            if old is None or (len(entry.code), -entry.weight) < (len(old[0]), -old[1]):
                best[entry.text] = (entry.code, entry.weight)
    return {text: code for text, (code, _) in best.items()}


ZHUYIN_INITIAL = dict(zip("b p m f d t n l g k h j q x zh ch sh r z c s".split(), "1qaz2wsxedcrfv5tgbyhn"))
ZHUYIN_FINAL = {
    "a": "8", "o": "i", "e": "k", "ai": "9", "ei": "o", "ao": "l", "ou": ".", "an": "0", "en": "p", "ang": ";",
    "eng": "/", "er": "-", "i": "u", "u": "j", "v": "m", "ia": "u8", "ie": "u,", "iao": "ul", "iu": "u.",
    "ian": "u0", "in": "up", "iang": "u;", "ing": "u/", "ua": "j8", "uo": "ji", "uai": "j9", "ui": "jo",
    "uan": "j0", "un": "jp", "uang": "j;", "ong": "j/", "ve": "m,", "ue": "m,", "iong": "m/", "van": "m0",
    "vn": "mp", "ueng": "j/", "": ""}
ZHUYIN_YW = {
    "yi": "i", "ya": "ia", "ye": "ie", "yao": "iao", "you": "iu", "yan": "ian", "yin": "in", "yang": "iang",
    "ying": "ing", "yong": "iong", "yu": "v", "yue": "ve", "yuan": "van", "yun": "vn", "wu": "u", "wa": "ua",
    "wo": "uo", "wai": "uai", "wei": "ui", "wan": "uan", "wen": "un", "wang": "uang", "weng": "ueng"}


def zhuyin(syllable):
    if syllable[0] in "yw":
        return ZHUYIN_FINAL[ZHUYIN_YW[syllable]]
    initial = syllable[:2] if syllable[:2] in ("zh", "ch", "sh") else syllable[0]
    if initial not in ZHUYIN_INITIAL:
        initial = ""
    final = syllable[len(initial):]
    if initial in ("j", "q", "x") and final.startswith("u"):
        final = "v" + final[1:]
    if final == "i" and initial in ("zh", "ch", "sh", "r", "z", "c", "s"):
        final = ""
    return ZHUYIN_INITIAL.get(initial, "") + ZHUYIN_FINAL[final]


VOICED = dict(zip("がぎぐげござじずぜぞだぢづでどばびぶべぼ", "かきくけこさしすせそたちつてとはひふへほ"))
HALF_VOICED = dict(zip("ぱぴぷぺぽ", "はひふへほ"))
SMALL = dict(zip("ゃゅょっぁぃぅぇぉ", "やゆよつあいうえお"))


def kana(text):
    pressed = []
    for ch in text:
        if ch in VOICED:
            pressed += [VOICED[ch], "゛"]
        elif ch in HALF_VOICED:
            pressed += [HALF_VOICED[ch], "゜"]
        elif ch == "を":
            pressed += ["shift", "わ"]
        elif ch in SMALL:
            pressed += ["shift", SMALL[ch]]
        else:
            pressed.append(ch)
    return pressed


def keyboards():
    found = {"pinyin26": ("qwerty", "zh")}
    for name, profile in shuangpin_profiles().items():
        codes = [*profile["initials"].values(), *profile["finals"].values(), *profile["zero"].values()]
        semicolon = any(";" in code for code in codes)
        found[f"shuangpin-{name}"] = ("qwerty-semicolon" if semicolon else "qwerty", "zh")
    found.update({"nine": ("nine", "zh"), "english26": ("qwerty", "en")})
    found.update({version: ("qwerty", "zh") for version in WUBI})
    found.update({name: (name, "zh") for name in ("fourteen", "eighteen", "zhuyin")})
    found.update({"romaji": ("romaji", "ja"), "jis": ("jis", "ja")})
    return found


KEYBOARDS = keyboards()


def known(keyboard):
    if keyboard not in KEYBOARDS:
        raise ValueError(f"没有这个键盘：{keyboard}")
    return KEYBOARDS[keyboard]


def layout_of(keyboard):
    return known(keyboard)[0]


def language_of(keyboard):
    return known(keyboard)[1]


def spell(keyboard, text, reading):
    known(keyboard)
    letters = reading.replace(" ", "")
    if keyboard in ("pinyin26", "romaji"):
        return list(letters)
    if keyboard == "english26":
        return ["space" if c == " " else c for c in reading]
    if keyboard.startswith("shuangpin-"):
        profile = shuangpin_profiles()[keyboard.removeprefix("shuangpin-")]
        return [c for syllable in reading.split() for c in encode(syllable, profile)]
    if keyboard == "nine":
        return [NINE[c] for c in letters]
    if keyboard in ("fourteen", "eighteen"):
        group = {c: g for g in (FOURTEEN if keyboard == "fourteen" else EIGHTEEN) for c in g}
        return [group[c] for c in letters]
    if keyboard in WUBI:
        codes, pressed = wubi_codes(keyboard), []
        for ch in text:
            if ch not in codes:
                raise ValueError(f"{keyboard} 没有单字 {ch}")
            pressed += [*codes[ch], *(["space"] if len(codes[ch]) < 4 else [])]
        return pressed
    if keyboard == "zhuyin":
        return [c for syllable in reading.split() for c in zhuyin(syllable)]
    return kana(text)
