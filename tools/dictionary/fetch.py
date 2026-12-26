#!/usr/bin/env python3
import argparse
import os
import sys
import urllib.request

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import build


def fetch(lock, cache):
    os.makedirs(cache, exist_ok=True)
    failed = []
    for input_id, item in sorted(lock["inputs"].items()):
        if "url" not in item:
            continue
        target = build.input_path(lock, input_id, None, cache)
        if os.path.isfile(target) and build._sha256(target) == item["sha256"]:
            continue
        partial = target + ".part"
        urllib.request.urlretrieve(item["url"], partial)
        if build._sha256(partial) != item["sha256"]:
            os.remove(partial)
            failed.append(input_id)
            continue
        os.replace(partial, target)
    return failed


def main(argv=None):
    parser = argparse.ArgumentParser(description="Download the locked upstream files into the cache.")
    parser.add_argument("--cache", default=build.DEFAULT_CACHE)
    args = parser.parse_args(argv)
    failed = fetch(build.load_lock(build.LOCK), args.cache)
    for input_id in failed:
        print("%s does not match the locked sha256" % input_id, file=sys.stderr)
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
