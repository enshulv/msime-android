#!/usr/bin/env python3
import argparse
import hashlib
import json
import os
import sys
from collections import namedtuple

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import build
import common
import packed
import pinyin

ROOT = "sources/pinyin-next/packs"
WEIGHT = 10


class Pack(namedtuple("Pack", "id directories files license digest")):
    def holds(self, relative):
        top = relative.split("/", 1)[0]
        return relative in self.files or any(rule(top) for rule in self.directories)


def _named(*names):
    return lambda top: top in names


def _discipline(top):
    return top in ("高职专科", "交叉学科") or (top.endswith("类") and top != "人类")


PACKS = (
    Pack("disciplines", (_discipline,), (), "CC-BY-SA-4.0", 
         "aa4674f58b033ca2410d4921d8a6f1a7174cd2373784dc60f870f0a02557386e"),
    Pack("works", (_named("动漫", "电影", "电视剧", "书籍"),), (), "CC-BY-SA-4.0", 
         "a043a2e397aed42417115a8cf5a0b45328f8b81b82197e8442e94411cba4c5e6"),
    Pack("places-brands", (_named("品牌"),), ("地理/通用.txt", "地理/中国行政区划地名.txt"), "CC-BY-SA-4.0 AND WTFPL", 
         "29c5820e68e3cd9a102bddf5402a6f00bdbe32f6e142bbafd1afa9feee28a332"),
    Pack("names", (), ("人类/人名.txt",), "CC-BY-4.0 AND GPL-3.0", 
         "ac57a34cd4049f14f8a6c3a58feaac489452b2906bee8e07a6af944c5baf599c"),
)


def selected(seed, pack):
    base = os.path.join(seed, *ROOT.split("/"))
    found = []
    for directory, _, names in os.walk(base):
        for name in names:
            path = os.path.join(directory, name)
            relative = os.path.relpath(path, base).replace(os.sep, "/")
            if name.endswith(".txt") and pack.holds(relative):
                found.append((relative, path))
    return sorted(found)


def digest(seed, pack):
    total = hashlib.sha256()
    for relative, path in selected(seed, pack):
        total.update(("%s\0%s\0" % (relative, build._sha256(path))).encode("utf-8"))
    return total.hexdigest()


def _unweighted(path):
    for line in common.data_lines(common.lines(path)):
        word, code, _ = line.split("\t")
        yield "%s\t%s\t%d" % (word, code, WEIGHT)


def records(seed, pack):
    return pinyin.records(*[_unweighted(path) for _, path in selected(seed, pack)])


def entries(path):
    return [(e.code, e.text, e.weight) for e in packed.read(path)]


def run(lock_path, seed, out, packs=PACKS):
    commit = build.load_lock(lock_path)["seed"]["commit"]
    if build.seed_commit(seed) != commit:
        raise build.LockError("the seed is not at %s" % commit)
    os.makedirs(out, exist_ok=True)
    built = {}
    for pack in packs:
        if pack.digest and digest(seed, pack) != pack.digest:
            raise build.LockError("the files of pack %s differ from the locked ones" % pack.id)
        target = os.path.join(out, "pack-%s.msd" % pack.id)
        packed.write(target, records(seed, pack))
        built[pack.id] = {
            "file": os.path.basename(target),
            "sha256": build._sha256(target),
            "bytes": os.path.getsize(target),
            "entries": packed.entry_count(target),
            "files": len(selected(seed, pack)),
            "digest": digest(seed, pack),
            "license": pack.license,
        }
    return built


def main(argv=None):
    parser = argparse.ArgumentParser(description="Build the downloadable professional dictionaries.")
    parser.add_argument("--seed", required=True)
    parser.add_argument("--out", required=True)
    args = parser.parse_args(argv)
    print(json.dumps(run(build.LOCK, args.seed, args.out), ensure_ascii=False, indent=1))
    return 0


if __name__ == "__main__":
    sys.exit(main())
