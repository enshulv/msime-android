#!/usr/bin/env python3
import argparse
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile

sys.dont_write_bytecode = True
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import engine_build  # noqa: E402
from checks import source  # noqa: E402
from checks.repo import Comparison, GitError, Repo, git  # noqa: E402

THRESHOLD = 0.8
WATCHED = ("engine/src", "engine/include")
EXTENSIONS = (".c", ".cc", ".cpp", ".h", ".hpp", ".inc")
UNITS = (".c", ".cc", ".cpp")


def changed_lines(diff):
    changed = {}
    path = None
    for line in diff.split("\n"):
        if line.startswith("+++ "):
            path = line[6:].rstrip("\t") if line.startswith("+++ b/") else None
        match = re.match(r"@@ -\S+ \+(\d+)(?:,(\d+))? @@", line)
        if match and path:
            start, count = int(match.group(1)), int(match.group(2) or 1)
            if count:
                changed.setdefault(path, set()).update(range(start, start + count))
    return changed


def evaluate(changed, coverage):
    total = 0
    missed = {}
    for path, lines in sorted(changed.items()):
        executable = coverage.get(path, {})
        relevant = sorted(n for n in lines if n in executable)
        total += len(relevant)
        unrun = [n for n in relevant if not executable[n]]
        if unrun:
            missed[path] = unrun
    if not total:
        return 1.0, missed
    return 1 - sum(map(len, missed.values())) / total, missed


def read_coverage(tree):
    gcov = shutil.which("gcov")
    if not gcov:
        raise SystemExit("缺少 gcov，它随 g++ 安装：sudo apt install g++")
    data = [os.path.join(d, f) for d, _, files in os.walk(tree) for f in files if f.endswith(".gcda")]
    if not data:
        raise SystemExit("跑完测试没有得到覆盖数据：tests/run_tests.sh 要用 g++（或 $CXX、$CXXFLAGS）编译并运行")
    coverage = {}
    real_tree = os.path.realpath(tree)
    for item in data:
        result = subprocess.run([gcov, "--json-format", "--stdout", os.path.basename(item)],
                                cwd=os.path.dirname(item), capture_output=True, check=True)
        for document in result.stdout.decode("utf-8").splitlines():
            if not document.startswith("{"):
                continue
            report = json.loads(document)
            for entry in report["files"]:
                path = os.path.join(report.get("current_working_directory", ""), entry["file"])
                relative = os.path.relpath(os.path.realpath(path), real_tree).replace(os.sep, "/")
                if not relative.startswith(tuple(w + "/" for w in WATCHED)):
                    continue
                lines = coverage.setdefault(relative, {})
                for line in entry["lines"]:
                    lines[line["line_number"]] = lines.get(line["line_number"], 0) + line["count"]
    return coverage


def main():
    for stream in (sys.stdout, sys.stderr):
        stream.reconfigure(encoding="utf-8", errors="replace")
    parser = argparse.ArgumentParser(description="引擎改动行的测试覆盖")
    parser.add_argument("--base", required=True)
    parser.add_argument("--root", default=os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
    options = parser.parse_args()
    repo = Repo(options.root)
    try:
        comparison = Comparison(repo, options.base)
        changes = comparison.changes()
        diff = git(repo.root, "diff", "-U0", "--find-renames", comparison.commit, "--", *WATCHED).decode("utf-8", "replace")
    except (GitError, OSError) as error:
        print("无法和基线 %s 比较：%s" % (options.base, error))
        return 1
    changed = {p: n for p, n in changed_lines(diff).items() if p.endswith(EXTENSIONS)}
    untracked = git(repo.root, "ls-files", "-z", "--others", "--exclude-standard", "--", *WATCHED).decode("utf-8")
    for path in untracked.split("\0"):
        if path.endswith(EXTENSIONS):
            changed[path] = set(range(1, repo.text(path).count("\n") + 2))
    if not changed or all(status == "D" for status, _, path in changes if path in changed):
        print("引擎没有改动行，跳过覆盖检查")
        return 0
    with tempfile.TemporaryDirectory(prefix="msime-cov-") as tree:
        engine_build.copy_tree(repo.root, tree)
        code, output, _ = engine_build.run_tests(tree, "--coverage -O0 -g")
        if code != 0:
            print(output[-4000:])
            print("引擎测试没过，无法量覆盖")
            return 1
        coverage = read_coverage(tree)
    for path in changed:
        if path.endswith(UNITS) and path not in coverage:
            lines = source.code_only(repo.text(path)).split("\n")
            coverage[path] = {n: 0 for n, text in enumerate(lines, 1) if text.strip(" \t{};\"")}
    ratio, missed = evaluate(changed, coverage)
    print("引擎改动行覆盖 %.0f%%（要求 %.0f%%）" % (ratio * 100, THRESHOLD * 100))
    if ratio >= THRESHOLD:
        return 0
    for path, lines in missed.items():
        print("%s：这些改动行没有任何测试执行到：%s" % (path, _ranges(lines)))
    print("正确写法：在 tests/ 加用到这些行的用例；执行不到的代码删掉")
    return 1


def _ranges(numbers):
    spans = []
    for number in numbers:
        if spans and number == spans[-1][1] + 1:
            spans[-1][1] = number
        else:
            spans.append([number, number])
    return "、".join(str(a) if a == b else "%d-%d" % (a, b) for a, b in spans)


if __name__ == "__main__":
    sys.exit(main())
