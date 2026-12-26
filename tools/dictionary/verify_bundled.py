#!/usr/bin/env python3
import argparse
import os
import sys
import tomllib

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import build

ROOT = os.path.normpath(os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", ".."))
FIELDS = ("sha256", "source", "license", "entries", "bytes", "credits")
PUBLISHED_ONLY = tuple(build.BUNDLED_PREFIX + name + ".msd"
                       for name in ("pinyin", "english", "wubi86", "wubi98", "wubixsj"))


def rows(path):
    with open(path, "rb") as source:
        return {row["path"]: row for row in tomllib.load(source)["asset"] if row["path"].startswith(build.BUNDLED_PREFIX)}


def differences(out, root):
    built = rows(os.path.join(out, build.REGISTRY))
    registered = rows(os.path.join(root, "contracts", "assets.toml"))
    problems = []
    for path, row in sorted(built.items()):
        if path in PUBLISHED_ONLY:
            continue
        committed = os.path.join(root, *path.split("/"))
        if not os.path.isfile(committed):
            problems.append("%s is built but not committed" % path)
        elif build._sha256(committed) != row["sha256"]:
            problems.append("%s differs from the rebuilt file" % path)
        for field in FIELDS:
            if registered.get(path, {}).get(field) != row[field]:
                problems.append("%s: contracts/assets.toml has a different %s" % (path, field))
    for path, row in sorted(registered.items()):
        if "entries" in row and path not in built:
            problems.append("%s is registered as a built dictionary but no longer built" % path)
    return problems


def main(argv=None):
    parser = argparse.ArgumentParser(description="Compare a fresh build with the committed dictionaries.")
    parser.add_argument("--out", required=True, help="output directory of build.py")
    parser.add_argument("--root", default=ROOT)
    args = parser.parse_args(argv)
    for path in PUBLISHED_ONLY:
        print("%s: not compared, it is the file published by the earlier release and build.py does not "
              "produce it; tools/dictionary/tests/test_content.py holds its content" % path)
    problems = differences(args.out, args.root)
    for problem in problems:
        print(problem, file=sys.stderr)
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
