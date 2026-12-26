#!/usr/bin/env python3
import glob
import io
import os
import posixpath
import re
import shutil
import subprocess
import sys
import tarfile
import tempfile
from xml.etree import ElementTree

sys.dont_write_bytecode = True
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import android_sdk  # noqa: E402
import engine_build  # noqa: E402
from checks.repo import Comparison, GitError, Repo, git  # noqa: E402

SUITES = (("engine", ("tests/",)), ("unit", ("app/src/test/",)))
TEST_PREFIXES = tuple(prefix for _, prefixes in SUITES for prefix in prefixes)
PRODUCT = ("engine", "app/src/main")
FIX_PREFIXES = ("fix:", "fix(")


def product_fixes(root, base):
    log = git(root, "log", "--no-merges", "--topo-order", "--reverse", "--format=%H %s", base + "..HEAD", "--", *PRODUCT)
    lines = (line.partition(" ") for line in log.decode("utf-8", "replace").splitlines())
    return [commit for commit, _, subject in lines if subject.startswith(FIX_PREFIXES)]


def extract_base(root, commit, destination):
    archive = git(root, "archive", "--format=tar", commit)
    with tarfile.open(fileobj=io.BytesIO(archive)) as tar:
        tar.extractall(destination, filter="data")


def overlay(tree, changed, read):
    for status, old, path in changed:
        if status in "DR" and old.startswith(TEST_PREFIXES):
            target = os.path.join(tree, old)
            if os.path.isfile(target):
                os.remove(target)
        if status != "D" and path.startswith(TEST_PREFIXES):
            target = os.path.join(tree, path)
            os.makedirs(os.path.dirname(target), exist_ok=True)
            with open(target, "wb") as handle:
                handle.write(read(path))


def _stem(path):
    return posixpath.splitext(posixpath.basename(path))[0]


def engine_failures(output, paths):
    names = {"%s.%s" % (p.split("/")[1], _stem(p)) for p in paths if p.count("/") >= 2}
    if any(p.startswith("tests/golden/") for p in paths):
        names.add("golden")
    failed = set(re.findall(r"^\s*\d+ - (\S+) \((?!Not Run)[^)]*\)", output, re.M))
    files = {posixpath.basename(p) for p in paths}
    reported = {posixpath.basename(f.replace("\\", "/")) for f in re.findall(r"^FAIL (.+?):\d+", output, re.M)}
    return (failed & names) | (reported & files), bool(failed or reported)


def unit_failures(tree, texts, paths):
    classes = {_stem(p) for p in paths} | {n for text in texts for n in re.findall(r"\bclass\s+(\w+)", text)}
    failed = []
    for report in glob.glob(os.path.join(tree, "app", "build", "test-results", "*", "*.xml")):
        for case in ElementTree.parse(report).iter("testcase"):
            if case.find("failure") is not None:
                failed.append(case.get("classname", ""))
    own = {name for name in failed if name.rsplit(".", 1)[-1].split("$")[0] in classes}
    return own, bool(failed)


def run_engine(root, tree, paths, texts):
    code, output, broken = engine_build.run_tests(tree)
    own, any_failure = engine_failures(output, paths) if code else (set(), False)
    return code, output, broken, own, any_failure


def run_unit(root, tree, paths, texts):
    gradlew = os.path.join(tree, "gradlew.bat" if os.name == "nt" else "gradlew")
    properties = os.path.join(root, "local.properties")
    if os.path.exists(properties):
        shutil.copy(properties, tree)
    elif not android_sdk.from_environment(os.environ):
        raise SystemExit("缺少 Android SDK：装好后设 ANDROID_HOME，或在仓库根写 local.properties（sdk.dir=...）")
    command = [gradlew] if os.name == "nt" else ["bash", gradlew]
    result = subprocess.run(command + ["testDebugUnitTest", "--console=plain"], cwd=tree, capture_output=True)
    output = (result.stdout + result.stderr).decode("utf-8", "replace")
    broken = "Compilation error" in output or "UnitTestKotlin FAILED" in output
    own, any_failure = unit_failures(tree, texts, paths) if result.returncode else (set(), False)
    return result.returncode, output, broken, own, any_failure


RUNNERS = {"engine": run_engine, "unit": run_unit}


def prove(repo, before, changed, read, label):
    paths = [path for status, _, path in changed if status != "D" and path.startswith(TEST_PREFIXES)]
    suites = [name for name, prefixes in SUITES if any(p.startswith(prefixes) for p in paths)]
    if not suites:
        print("%s 没有带任何测试改动。修缺陷的提交要在同一个提交里带一条改之前会失败的测试" % label)
        return False
    texts = [read(p).decode("utf-8", "replace") for p in paths]
    reasons = []
    with tempfile.TemporaryDirectory(prefix="msime-red-") as tree:
        extract_base(repo.root, before, tree)
        overlay(tree, changed, read)
        for suite in suites:
            code, output, broken, own, any_failure = RUNNERS[suite](repo.root, tree, paths, texts)
            if own and not broken:
                print("%s 证明成立：%s 测试在修复前的产品代码上失败（%s）" % (label, suite, "、".join(sorted(own))))
                return True
            if code:
                print(output[-3000:])
            if broken:
                reasons.append("%s 测试在修复前的代码上编译不过，编译不过不算红；用例只用修复前已有的接口写" % suite)
            elif code and not any_failure:
                reasons.append("%s 测试没跑成：退出码非零但没有任何用例失败，看上面的输出修环境" % suite)
            elif code:
                reasons.append("%s 测试里失败的用例不在本次提交改的测试文件里" % suite)
            else:
                reasons.append("%s 测试在修复前的产品代码上全部通过" % suite)
    print("%s 没有证明咬得住：%s" % (label, "；".join(reasons)))
    return False


def commit_changes(root, commit):
    out = git(root, "diff-tree", "-r", "--no-commit-id", "--find-renames", "--name-status", "-z", commit + "^", commit)
    fields = out.decode("utf-8").split("\0")
    changes, index = [], 0
    while index < len(fields) - 1:
        status = fields[index][0]
        width = 3 if status in "RC" else 2
        changes.append((status, fields[index + 1], fields[index + width - 1]))
        index += width
    return changes


def main():
    for stream in (sys.stdout, sys.stderr):
        stream.reconfigure(encoding="utf-8", errors="replace")
    if len(sys.argv) != 2:
        print("用法：tools/prove_red.sh <基线>", file=sys.stderr)
        return 2
    base = sys.argv[1]
    root = os.environ.get("MSIME_ROOT") or os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    repo = Repo(root)
    proofs = []
    try:
        git(repo.root, "rev-parse", "--verify", "--quiet", base + "^{commit}")
        fixes = product_fixes(repo.root, base)
        for commit in fixes:
            proofs.append(prove(repo, commit + "^", commit_changes(repo.root, commit),
                                lambda p, c=commit: git(repo.root, "show", "%s:%s" % (c, p)), "提交 " + commit[:9]))
        if not fixes:
            if not os.environ.get("PR_TITLE", "").startswith(FIX_PREFIXES):
                print("跳过：%s 之后没有改动 %s 的 fix 提交" % (base, " 或 ".join(PRODUCT)))
                return 0
            comparison = Comparison(repo, base)
            proofs.append(prove(repo, comparison.commit, comparison.changes(), repo.bytes, "本 PR"))
    except (GitError, OSError) as error:
        print("无法和基线 %s 比较：%s" % (base, error))
        return 1
    return 0 if all(proofs) else 1


if __name__ == "__main__":
    sys.exit(main())
