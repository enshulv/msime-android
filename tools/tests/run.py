#!/usr/bin/env python3
import os
import subprocess
import sys
import unittest
from concurrent.futures import ThreadPoolExecutor

HERE = os.path.dirname(os.path.abspath(__file__))


def identifiers(suite):
    for item in suite:
        if isinstance(item, unittest.TestSuite):
            yield from identifiers(item)
        else:
            yield item.id()


def main():
    sys.dont_write_bytecode = True
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    sys.path.insert(0, HERE)
    names = list(identifiers(unittest.defaultTestLoader.discover(HERE, top_level_dir=HERE)))
    if "--quick" in sys.argv[1:]:
        names = [n for n in names if not n.startswith("test_attacks_")]
    if any(name.startswith("unittest.loader.") for name in names):
        return subprocess.run([sys.executable, "-B", "-m", "unittest", "discover", "-s", HERE, "-t", HERE]).returncode
    workers = min(16, os.cpu_count() or 4)
    environment = dict(os.environ, PYTHONDONTWRITEBYTECODE="1", PYTHONUTF8="1")

    def run(group):
        return subprocess.run([sys.executable, "-B", "-m", "unittest"] + group, cwd=HERE, env=environment,
                              capture_output=True)

    with ThreadPoolExecutor(workers) as pool:
        results = list(pool.map(run, [g for g in (names[i::workers] for i in range(workers)) if g]))
    for result in results:
        if result.returncode:
            print(result.stderr.decode("utf-8", "replace"))
    failed = sum(1 for r in results if r.returncode)
    print("闸门脚本自测 %d 条：%s" % (len(names), "有失败" if failed else "通过"))
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
