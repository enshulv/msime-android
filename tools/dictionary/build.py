#!/usr/bin/env python3
import argparse
import csv
import hashlib
import json
import os
import sys
import tomllib
from collections import namedtuple
from concurrent.futures import ProcessPoolExecutor

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import common
import english
import legacy
import letters
import packed
import pinyin
import radicals
import symbols
import syllables
import wubi
import zhuyin

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.normpath(os.path.join(HERE, "..", ".."))
LOCK = os.path.join(HERE, "sources.lock.json")
PINS = os.path.join(HERE, "first_choice.tsv")
DEFAULT_CACHE = os.path.join(os.path.expanduser("~"), ".cache", "msime-dictionary")
REGISTRY = "assets.toml"
CREDITS = "CREDITS.txt"
BUNDLED_PREFIX = "app/src/main/assets/dict/"
DOWNLOAD = "download"
STAGED = "staged"
INITIALS = ":initials"

Asset = namedtuple("Asset", "name builder roles place", defaults=("",))
Context = namedtuple("Context", "paths lock pins initial_pins")


class _AnyWord:
    def __contains__(self, word):
        return True


ANY_CHINESE = _AnyWord()


class LockError(Exception):
    pass


def _all(context, role):
    return [common.lines(path) for path in context.paths.get(role, [])]


def _chain(context, role):
    for source in _all(context, role):
        yield from source


def _csv_rows(context, role):
    csv.field_size_limit(10**7)
    for path in context.paths.get(role, []):
        with open(path, encoding="utf-8", newline="") as source:
            yield from csv.DictReader(source)


def _published(context):
    return [entry for path in context.paths.get("published", []) for entry in legacy.read(path)]


def _tier(context):
    published = _published(context)
    return {
        "weight_above": context.lock["pinyin_weight_above"],
        "keep": frozenset((entry.code, entry.text) for entry in published),
    }


def _lexicon(context, **tier):
    found = {}
    for (code, word), weight in pinyin.chosen(*_all(context, "base"), **tier).items():
        if weight > found.get(word, -1):
            found[word] = weight
    return found


def _build_pinyin(context):
    tier = _tier(context)
    spelled = {(r.code, r.text) for r in letters.records(_chain(context, "letters"))} if "letters" in context.paths else set()
    unspelled = [
        entry for entry in _published(context)
        if pinyin.has_latin_letter(entry.text) and (entry.code.replace("'", ""), entry.text) not in spelled
    ]
    records = pinyin.records(
        *_all(context, "base"),
        ["%s\t%s\t%d" % (entry.text, entry.code, entry.weight) for entry in unspelled],
        pins=context.pins,
        initial_pins=context.initial_pins,
        latin=frozenset((entry.code, entry.text) for entry in unspelled),
        **tier,
    )
    found = {(r.code, r.text) for r in records}
    missing = sorted(
        (code, word) for code, word in tier["keep"] - found if (code.replace("'", ""), word) not in spelled
    )
    if missing:
        raise LockError(
            "%d published words are in neither dictionary, first %s"
            % (len(missing), ", ".join("%s %s" % key for key in missing[:40]))
        )
    return records


def _build_letters(context):
    return letters.records(_chain(context, "letters"))


def _build_wubi86(context):
    return wubi.records(weighted=_all(context, "table") + _all(context, "supplement"), pins=context.pins)


def _build_wubi98(context):
    shipped = [entry for path in context.paths["published"] for entry in legacy.read(path)]
    characters = set()
    for path in context.paths["common"]:
        characters.update(wubi.common_characters(_zip_member(path, "Unihan_OtherMappings.txt")))
    return wubi.completion(shipped, _chain(context, "table"), characters)


def _build_wubixsj(context):
    singles = [wubi.single_characters(source) for source in _all(context, "table")]
    return wubi.records(ordered=singles, weighted=_all(context, "supplement"), pins=context.pins)


def _build_zhuyin(context):
    return zhuyin.records(
        _all(context, "counted"), _all(context, "uncounted"), _chain(context, "occurrences"), pins=context.pins
    )


def _english_records(context):
    if context.lock["english_words"] == "seed":
        return english.records(
            _all(context, "seed_words"), _chain(context, "counts"), _chain(context, "custom"), pins=context.pins
        )
    frequency = english.counts(_chain(context, "counts"))
    listed = set()
    for path in context.paths.get("scowl", []):
        listed.update(english.scowl_words(path))
    for row in _csv_rows(context, "ecdict"):
        listed.add(row["word"])
    words = sorted(w for w in listed if w.isascii() and w.replace("'", "").isalpha() and w.lower() in frequency)
    return english.records([words], _chain(context, "counts"), _chain(context, "custom"), pins=context.pins)


def _build_phrases(context):
    return english.phrases(_chain(context, "phrases"))


def _annotated_words(context):
    words = english.codes(_all(context, "words"))
    for path in context.paths.get("scowl", []):
        words.update(word.lower() for word in english.scowl_words(path) if word.isascii())
    words.update(english.marked_words(_csv_rows(context, "ecdict")))
    return words


def _build_phonetics(context):
    return english.phonetics(_chain(context, "cmudict"), _annotated_words(context))


def _build_en_zh(context):
    records = english.glosses(_csv_rows(context, "ecdict"), _annotated_words(context))
    return english.override_glosses(records, _chain(context, "hand_written"))


def _build_zh_en(context):
    records = english.chinese_glosses(_csv_rows(context, "ecdict"), ANY_CHINESE)
    return english.extend_chinese_glosses(
        records, _chain(context, "machine"), ANY_CHINESE, custom=_chain(context, "hand_written")
    )


def _build_radicals(context):
    frequency = {w: weight for w, weight in _lexicon(context).items() if len(w) == 1}
    return radicals.records(_chain(context, "decompositions"), _chain(context, "readings"), frequency)


def _build_symbols(context):
    return symbols.records(_chain(context, "groups"), _chain(context, "typst"), _chain(context, "names"))


def _build_syllables(context):
    lines = ["# source: Unihan %s kHanyuPinlu" % context.lock["unihan_version"]]
    for path in context.paths["unihan"]:
        lines.append("# sha256: %s" % _sha256(path))
    for path in context.paths["unihan"]:
        for syllable, total in syllables.table(_zip_member(path, "Unihan_Readings.txt")):
            lines.append("%s\t%d" % (syllable, total))
    return "\n".join(lines) + "\n"


def _zip_member(path, member):
    import zipfile

    with zipfile.ZipFile(path) as archive:
        return archive.read(member).decode("utf-8").splitlines()


BUILDERS = {
    "pinyin": _build_pinyin,
    "letters": _build_letters,
    "wubi86": _build_wubi86,
    "wubi98": _build_wubi98,
    "wubixsj": _build_wubixsj,
    "zhuyin": _build_zhuyin,
    "english": _english_records,
    "phrases": _build_phrases,
    "phonetics": _build_phonetics,
    "en_zh": _build_en_zh,
    "zh_en": _build_zh_en,
    "radicals": _build_radicals,
    "symbols": _build_symbols,
    "syllables": _build_syllables,
}

PINYIN_BASE = ["pinyin-%s" % n for n in ("1", "2", "3", "4", "5", "6", "7", "8plus")] + ["custom-words"]
ENGLISH_ROLES = {
    "seed_words": ["rime-ice-en", "rime-ice-en-supplement", "scowl-seed"],
    "counts": ["google-word-counts"],
    "custom": ["custom-english"],
    "scowl": ["scowl-upstream"],
    "ecdict": ["ecdict"],
}
ANNOTATED_ROLES = {"words": ["scowl-seed"], "scowl": ["scowl-upstream"], "ecdict": ["ecdict"]}
CLEAN_ONLY = ("scowl", "ecdict")
SEED_ONLY = ("seed_words",)

ASSETS = [
    Asset("pinyin.msd", "pinyin", {"base": PINYIN_BASE, "published": ["published-pinyin"], "letters": ["wanxiang-mixed"]}),
    Asset("letters.msd", "letters", {"letters": ["wanxiang-mixed"], "notice": ["wanxiang-license"]}),
    Asset("wubi86.msd", "wubi86", {"table": ["wubi86-jidian"], "supplement": ["wubi86-supplement"]}),
    Asset("wubi98.msd", "wubi98", {"published": ["published-wubi98"], "table": ["wubi98"], "common": ["unihan"]}),
    Asset("wubixsj.msd", "wubixsj", {"table": ["wubixsj-byujiang"], "supplement": ["wubixsj-supplement"]}),
    Asset("zhuyin.msd", "zhuyin", {"counted": ["tsi", "zhuyin-word"], "uncounted": ["mcbopomofo"], "occurrences": ["phrase-occ"]}),
    Asset("english.msd", "english", ENGLISH_ROLES),
    Asset("english_phonetics.msd", "phonetics", {**ANNOTATED_ROLES, "cmudict": ["cmudict"], "notice": ["cmudict-license", "ecdict-license"]}),
    Asset("english_gloss.msd", "en_zh", {**ANNOTATED_ROLES, "notice": ["ecdict-license"], "hand_written": ["english-gloss-words"]}),
    Asset("chinese_gloss.msd", "zh_en", {"ecdict": ["ecdict"], "notice": ["ecdict-license"], "machine": ["cn-en"], "hand_written": ["custom-translations", "chinese-gloss-words"]}),
    Asset("radicals.msd", "radicals", {"decompositions": ["chaizi"], "readings": ["pinyin-data"], "base": PINYIN_BASE}, place=STAGED),
    Asset("symbol_codes.msd", "symbols", {"groups": ["wanxiang-symbols"], "typst": ["codex-symbols"], "names": ["symbol-names"]}, place=STAGED),
    Asset("syllable_frequency.tsv", "syllables", {"unihan": ["unihan"]}),
    Asset("english_phrases.msd", "phrases", {"phrases": ["ecdict-phrases"]}, place=DOWNLOAD),
]


def _sha256(path):
    digest = hashlib.sha256()
    with open(path, "rb") as source:
        for block in iter(lambda: source.read(1 << 20), b""):
            digest.update(block)
    return digest.hexdigest()


def load_lock(path):
    with open(path, encoding="utf-8") as source:
        return json.load(source)


def included(lock, input_id):
    item = lock["inputs"][input_id]
    return not item.get("gpl") or item.get("shipped", False) or lock["allow_gpl"]


def _roles(lock, asset):
    roles = asset.roles
    if asset.builder == "english":
        unused = SEED_ONLY if lock["english_words"] == "clean" else CLEAN_ONLY
        roles = {role: ids for role, ids in roles.items() if role not in unused}
    return {role: [i for i in ids if included(lock, i)] for role, ids in roles.items()}


def _used_inputs(lock, asset):
    return sorted({i for ids in _roles(lock, asset).values() for i in ids})


def input_path(lock, input_id, seed, cache):
    item = lock["inputs"][input_id]
    if "seed" in item:
        return os.path.join(seed, *item["seed"].split("/"))
    if "local" in item:
        return os.path.join(ROOT, *item["local"].split("/"))
    return os.path.join(cache, item.get("file") or item["url"].rsplit("/", 1)[-1])


def seed_commit(seed):
    git = os.path.join(seed, ".git")
    try:
        head = "".join(common.lines(os.path.join(git, "HEAD"))).strip()
        if not head.startswith("ref: "):
            return head
        reference = head[5:]
        loose = os.path.join(git, *reference.split("/"))
        if os.path.exists(loose):
            return "".join(common.lines(loose)).strip()
        for line in common.lines(os.path.join(git, "packed-refs")):
            if line.endswith(" " + reference):
                return line.split()[0]
    except OSError as error:
        raise LockError("cannot read the seed commit: %s" % error)
    raise LockError("cannot resolve the seed commit %s" % reference)


def verify(lock, seed, cache, input_ids):
    commit = seed_commit(seed)
    if commit != lock["seed"]["commit"]:
        raise LockError("seed commit is %s, lock wants %s" % (commit, lock["seed"]["commit"]))
    for input_id in sorted(input_ids):
        path = input_path(lock, input_id, seed, cache)
        if not os.path.isfile(path):
            raise LockError("input %s is missing: %s" % (input_id, path))
        if _sha256(path) != lock["inputs"][input_id]["sha256"]:
            raise LockError("input %s does not match the lock: %s" % (input_id, path))


def read_pins(path):
    pins = {}
    if path and os.path.exists(path):
        for line in common.data_lines(common.lines(path)):
            name, code, text = line.split("\t")
            pins.setdefault(name, set()).add((code, text))
    return pins


def _relative(asset):
    return asset.place + "/" + asset.name if asset.place else asset.name


def _produce(job):
    asset, context, target = job
    result = BUILDERS[asset.builder](context)
    if isinstance(result, str):
        with open(target, "w", encoding="utf-8", newline="\n") as out:
            out.write(result)
    else:
        packed.write(target, result)


def _entry_count(path):
    if path.endswith(".msd"):
        return packed.entry_count(path)
    return sum(1 for _ in common.data_lines(common.lines(path)))


def _credits(item):
    return item["credit"] if isinstance(item["credit"], list) else [item["credit"]]


def _registry_path(relative):
    return relative if "/" in relative else BUNDLED_PREFIX + relative


def _toml_string(value):
    return json.dumps(value, ensure_ascii=False)


def _combined_license(licenses):
    found = sorted({part for license_name in licenses for part in license_name.split(" AND ")})
    return "unknown" if "unknown" in found else " AND ".join(found)


def _registry_text(rows):
    out = []
    for row in rows:
        out.append("[[asset]]")
        for key in ("path", "sha256", "source", "license"):
            out.append("%s = %s" % (key, _toml_string(row[key])))
        out.append("entries = %d" % row["entries"])
        out.append("bytes = %d" % row["bytes"])
        out.append("credits = [%s]" % ", ".join(map(_toml_string, row["credits"])))
        out.append("")
    return "\n".join(out)


def _credits_text(rows):
    used = {}
    for row in rows:
        for credit in row["credits"]:
            used.setdefault(credit, []).append(row["path"].rsplit("/", 1)[-1])
    out = ["词库与数据来源", ""]
    for credit in sorted(used):
        out.append(credit)
        out.append("  用于: " + ", ".join(sorted(used[credit])))
        out.append("")
    return "\n".join(out)


def _write_text(path, text):
    with open(path, "w", encoding="utf-8", newline="\n") as out:
        out.write(text)


def run(lock_path, seed, cache, out, assets=ASSETS, pins_path=PINS, jobs=None):
    lock = load_lock(lock_path)
    verify(lock, seed, cache, {i for asset in assets for i in _used_inputs(lock, asset)})
    pins = read_pins(pins_path)
    jobs_list = []
    for asset in assets:
        paths = {r: [input_path(lock, i, seed, cache) for i in ids] for r, ids in _roles(lock, asset).items()}
        context = Context(
            paths, lock, frozenset(pins.get(asset.name, ())), frozenset(pins.get(asset.name + INITIALS, ()))
        )
        target = os.path.join(out, *_relative(asset).split("/"))
        os.makedirs(os.path.dirname(target), exist_ok=True)
        jobs_list.append((asset, context, target))

    workers = jobs or min(4, os.cpu_count() or 1)
    if workers == 1:
        for job in jobs_list:
            _produce(job)
    else:
        with ProcessPoolExecutor(workers) as pool:
            list(pool.map(_produce, jobs_list))

    rows = []
    for asset, _, target in jobs_list:
        used = _used_inputs(lock, asset)
        inputs = [lock["inputs"][i] for i in used]
        described = []
        for input_id, item in zip(used, inputs):
            origin = item.get("seed") or item.get("local") or item["url"]
            described.append("%s@%s" % (origin, item["sha256"][:12]))
        note = lock.get("notes", {}).get(asset.name)
        rows.append(
            {
                "path": _registry_path(_relative(asset)),
                "sha256": _sha256(target),
                "source": "tools/dictionary; msime-seed-dicts %s; %s%s"
                % (lock["seed"]["commit"], ", ".join(described), "；" + note if note else ""),
                "license": _combined_license(item["license"] for item in inputs),
                "entries": _entry_count(target),
                "bytes": os.path.getsize(target),
                "credits": sorted({credit for item in inputs for credit in _credits(item)}),
            }
        )
    _write_text(os.path.join(out, REGISTRY), _registry_text(rows))
    _write_text(os.path.join(out, CREDITS), _credits_text(rows))


def check(out):
    try:
        with open(os.path.join(out, REGISTRY), "rb") as source:
            rows = tomllib.load(source)["asset"]
    except (OSError, KeyError, tomllib.TOMLDecodeError) as error:
        return ["%s is unreadable: %s" % (REGISTRY, error)]
    problems = []
    registered = {REGISTRY, CREDITS}
    for row in rows:
        relative = row["path"].removeprefix(BUNDLED_PREFIX)
        registered.add(relative)
        path = os.path.join(out, *relative.split("/"))
        if not os.path.isfile(path):
            problems.append("%s is missing" % relative)
            continue
        if os.path.getsize(path) != row["bytes"]:
            problems.append("%s has %d bytes, registry says %d" % (relative, os.path.getsize(path), row["bytes"]))
        if _sha256(path) != row["sha256"]:
            problems.append("%s does not match its registered sha256" % relative)
            continue
        if _entry_count(path) != row["entries"]:
            problems.append("%s entry count differs from the registry" % relative)
    for directory, _, files in os.walk(out):
        for name in files:
            relative = os.path.relpath(os.path.join(directory, name), out).replace(os.sep, "/")
            if relative not in registered:
                problems.append("%s is not registered" % relative)
    credits_path = os.path.join(out, CREDITS)
    expected = hashlib.sha256(_credits_text(rows).encode("utf-8")).hexdigest()
    if not os.path.isfile(credits_path) or _sha256(credits_path) != expected:
        problems.append("%s does not match the registry" % CREDITS)
    return problems


def main(argv=None):
    parser = argparse.ArgumentParser(description="Build the shipped dictionaries from locked sources.")
    parser.add_argument("--seed", help="checkout of msime-seed-dicts at the locked commit")
    parser.add_argument("--out", required=True)
    parser.add_argument("--cache", default=DEFAULT_CACHE, help="downloads made by fetch.py")
    parser.add_argument("--check", action="store_true", help="only compare the assets in --out with their registry")
    parser.add_argument("--jobs", type=int)
    args = parser.parse_args(argv)
    if args.check:
        problems = check(args.out)
        for problem in problems:
            print(problem, file=sys.stderr)
        return 1 if problems else 0
    if not args.seed:
        parser.error("--seed is required to build")
    try:
        run(LOCK, args.seed, args.cache, args.out, jobs=args.jobs)
    except LockError as error:
        print(error, file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
