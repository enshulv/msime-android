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
from test_cases import annotated, changed_cases, kotlin_cases  # noqa: E402

SUITES = (("engine", ("tests/",)), ("unit", ("app/src/test/",)))
TEST_PREFIXES = tuple(prefix for _, prefixes in SUITES for prefix in prefixes)
PRODUCT = ("engine", "app/src/main")
PRODUCT_PREFIXES = tuple(path + "/" for path in PRODUCT)
FIX_PREFIXES = ("fix:", "fix(")
UNCHANGED = "Unchanged-behavior:"
SHORTEST_REASON = 4


def product_fixes(root, base):
    log = git(root, "log", "--no-merges", "--topo-order", "--reverse", "--format=%H %s", base + "..HEAD", "--", *PRODUCT)
    lines = (line.partition(" ") for line in log.decode("utf-8", "replace").splitlines())
    return [commit for commit, _, subject in lines if subject.startswith(FIX_PREFIXES)]


def extract_base(root, commit, destination):
    archive = git(root, "archive", "--format=tar", commit)
    with tarfile.open(fileobj=io.BytesIO(archive)) as tar:
        tar.extractall(destination, filter="data")


def files_of(root, commit):
    with tarfile.open(fileobj=io.BytesIO(git(root, "archive", "--format=tar", commit))) as tar:
        return {member.name: tar.extractfile(member).read() for member in tar.getmembers() if member.isfile()}


def content(tree, path):
    target = os.path.join(tree, path)
    if not os.path.isfile(target):
        return None
    with open(target, "rb") as handle:
        return handle.read()


def switch(tree, before, after):
    gone = before.keys() - after.keys()
    for path in gone:
        if content(tree, path) is not None:
            os.remove(os.path.join(tree, path))
    for path, data in after.items():
        if content(tree, path) != data:
            os.makedirs(os.path.dirname(os.path.join(tree, path)), exist_ok=True)
            with open(os.path.join(tree, path), "wb") as handle:
                handle.write(data)
    return sorted(path for path in gone | after.keys() if content(tree, path) != after.get(path))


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


def engine_programs(paths):
    names = {"%s.%s" % (p.split("/")[1], _stem(p)) for p in paths if p.count("/") >= 2 and p.endswith(".cpp")}
    if any(p.startswith("tests/golden/") for p in paths):
        names.add("golden")
    return names


ENGINE_CASE = re.compile(r"tests/[^/]+/[^/]+_test\.cpp")
CASES_WITHOUT_OWN_TARGET = ("tests/resources/without_kenlm_test.cpp",)


def engine_targets(touched):
    cases = [path for path in touched if path.startswith("tests/")]
    if not all(ENGINE_CASE.fullmatch(path) and path not in CASES_WITHOUT_OWN_TARGET for path in cases):
        return []
    return sorted(engine_programs(cases))


def engine_failures(output, paths):
    failed = set(re.findall(r"^\s*\d+ - (\S+) \((?!Not Run)[^)]*\)", output, re.M))
    files = {posixpath.basename(p) for p in paths}
    reported = {posixpath.basename(f.replace("\\", "/")) for f in re.findall(r"^FAIL (.+?):\d+", output, re.M)}
    return (failed & engine_programs(paths)) | (reported & files), bool(failed or reported)


def unit_results(tree):
    for report in glob.glob(os.path.join(tree, "app", "build", "test-results", "*", "*.xml")):
        for case in ElementTree.parse(report).iter("testcase"):
            owner = re.split(r"[.$]", case.get("classname", ""))[-1]
            raw = case.get("name", "")
            name = re.sub(r"(\(\))?(\[[^\]]*\])?$", "", raw)
            red = case.find("failure") is not None
            passed = not red and case.find("error") is None and case.find("skipped") is None
            yield case.get("classname", ""), owner, name, red, raw, passed


def subclasses(tree, owner):
    pattern = re.compile(r"\bclass\s+(\w+)[^{\n]*:\s*(?:[\w.]+\.)?%s\b" % re.escape(owner))
    found = set()
    for path in glob.glob(os.path.join(tree, "app", "src", "test", "**", "*.kt"), recursive=True):
        with open(path, encoding="utf-8", errors="replace") as handle:
            found.update(pattern.findall(handle.read()))
    return found


def is_class(classname, package, owner):
    if not package:
        return re.split(r"[.$]", classname)[-1] == owner
    top, _, nested = classname.rpartition("$")
    if top:
        return nested == owner and top.startswith(package + ".")
    return classname == "%s.%s" % (package, owner)


def case_states(tree, results, cases):
    states = {}
    for package, owner, name in cases:
        runs = [red for classname, _, run_name, red, _, _ in results
                if run_name == name and is_class(classname, package, owner)]
        if not runs:
            heirs = subclasses(tree, owner)
            runs = [red for _, run_owner, run_name, red, _, _ in results if run_name == name and run_owner in heirs]
        label = "%s.%s" % (owner, name)
        states[label] = any(runs) and states.get(label, True)
    return states


class Outcome:
    def __init__(self, code, output, broken, own=(), any_failure=False, states=None, red=(), passed=()):
        self.code, self.output, self.broken = code, output, broken
        self.own, self.any_failure, self.states = set(own), any_failure, states or {}
        self.red, self.passed, self.rejected = set(red), set(passed), None

    def unjudged(self):
        if self.rejected:
            return self.rejected
        if self.broken:
            return "测试在修复前的代码上编译不过，编译不过不算红；用例只用修复前已有的接口写"
        if self.code and not self.any_failure:
            return "测试没跑成：退出码非零但没有任何用例失败，看上面的输出修环境"
        return None


def run_engine(root, tree, paths, texts, cases, fix, touched):
    targets = engine_targets(touched)
    if targets:
        print("engine 只编、只跑改到的用例：%s" % "、".join(targets), flush=True)
    code, output, broken = engine_build.run_tests(tree, targets=targets)
    own, any_failure = engine_failures(output, paths) if code else (set(), False)
    ran = set(re.findall(r"Test\s+#\d+:\s+(\S+)", output))
    states = {name: name in own for name in engine_programs(paths) & ran}
    outcome = Outcome(code, output, broken, own, any_failure, states)
    missing = [name for name in targets if name not in ran]
    if missing and not broken:
        outcome.rejected = "要跑的引擎用例没有出现在结果里（%s），测试没跑成" % "、".join(missing)
    return outcome


def judged_classes(paths, texts):
    return {_stem(p) for p in paths} | {n for text in texts for n in re.findall(r"\bclass\s+(\w+)", text)}


def filtered_classes(tree, paths, texts, cases):
    if not all(path.endswith((".kt", ".java")) for path in paths) or not any(map(annotated, texts)):
        return []
    names = judged_classes(paths, texts)
    names |= {owner for _, owner, _ in cases if owner}
    pending = list(names)
    while pending:
        found = subclasses(tree, pending.pop()) - names
        names |= found
        pending.extend(found)
    return sorted(names)


def run_unit(root, tree, paths, texts, cases, fix, touched):
    own = [(path, text) for path, text in zip(paths, texts) if path.startswith(dict(SUITES)["unit"])]
    paths, texts = [path for path, _ in own], [text for _, text in own]
    gradlew = os.path.join(tree, "gradlew.bat" if os.name == "nt" else "gradlew")
    properties = os.path.join(root, "local.properties")
    if os.path.exists(properties):
        shutil.copy(properties, tree)
    elif not android_sdk.from_environment(os.environ):
        raise SystemExit("缺少 Android SDK：装好后设 ANDROID_HOME，或在仓库根写 local.properties（sdk.dir=...）")
    command = [gradlew] if os.name == "nt" else ["bash", gradlew]
    names = filtered_classes(tree, paths, texts, cases)
    if not names:
        print("unit 从改到的测试文件推不出该跑哪些类，跑整套")
        return judge_unit(tree, command, [], paths, texts, cases)
    print("unit 只跑改到的类和它们的子类：%s" % "、".join(names), flush=True)
    outcome = judge_unit(tree, command, names, paths, texts, cases)
    if outcome.broken:
        return outcome
    if outcome.own:
        return confirmed(outcome, tree, command, names, paths, texts, cases, fix)
    print("unit 这些类里没有看到改到的用例失败，改跑整套再下结论", flush=True)
    return judge_unit(tree, command, [], paths, texts, cases)


def confirmed(outcome, tree, command, names, paths, texts, cases, fix):
    print("unit 换成修复后的代码，用同一组类再跑一次", flush=True)
    wrong = fix()
    if wrong:
        outcome.rejected = "换成修复后的文件与提交对不上：%s" % "、".join(wrong)
        return outcome
    shutil.rmtree(os.path.join(tree, "app", "build", "test-results"), ignore_errors=True)
    after = judge_unit(tree, command, names, paths, texts, cases)
    unjudged = "修复后的代码上编译不过" if after.broken else after.unjudged()
    runs = (outcome.red - after.passed) | after.red
    still = {"%s.%s" % (re.split(r"[.$]", classname)[-1], name) for classname, name in runs}
    if unjudged:
        outcome.rejected, outcome.output = "换成修复后的代码后，%s" % unjudged, after.output
    elif still:
        outcome.rejected = ("单独跑本来就不过：换成修复后的代码、只跑这些类，仍然没有通过（%s）" % "、".join(sorted(still)))
        outcome.output = after.output
    return outcome


def simple(classname):
    return classname.rsplit(".", 1)[-1].split("$")[0]


def judge_unit(tree, command, names, paths, texts, cases):
    filters = [argument for name in names for argument in ("--tests", "*" + name)]
    result = subprocess.run(command + ["testDebugUnitTest", *filters, "--console=plain"], cwd=tree,
                            capture_output=True)
    output = (result.stdout + result.stderr).decode("utf-8", "replace")
    broken = "Compilation error" in output or "UnitTestKotlin FAILED" in output
    results = list(unit_results(tree))
    classes = judged_classes(paths, texts)
    failed = [classname for classname, _, _, red, _, _ in results if red] if result.returncode else []
    own = {name for name in failed if simple(name) in classes}
    filtered = classes | set(names)
    red_runs = {(classname, raw) for classname, _, _, red, raw, _ in results if red and simple(classname) in filtered}
    passed_runs = {(classname, raw) for classname, _, _, _, raw, passed in results if passed}
    return Outcome(result.returncode, output, broken, own, bool(failed), case_states(tree, results, cases),
                   red_runs, passed_runs)


RUNNERS = {"engine": run_engine, "unit": run_unit}


def declared(message, case):
    reasons = re.findall(r"^%s[ \t]*%s[ \t]*:(.*)$" % (UNCHANGED, re.escape(case)), message, re.M)
    return any(sum(map(str.isalnum, reason)) >= SHORTEST_REASON for reason in reasons)


def unread_annotations(paths, texts):
    for path, text in zip(paths, texts):
        if path.endswith(".kt") and len(kotlin_cases(text)) != annotated(text):
            yield "%s 认出 %d 条用例，`@Test` 有 %d 个" % (path, len(kotlin_cases(text)), annotated(text))


def prove(repo, before, changed, read, label, message, after):
    paths = [path for status, _, path in changed if status != "D" and path.startswith(TEST_PREFIXES)]
    suites = [name for name, prefixes in SUITES if any(p.startswith(prefixes) for p in paths)]
    if not suites:
        print("%s 没有带任何测试改动。修缺陷的提交要在同一个提交里带一条改之前会失败的测试" % label)
        return False
    texts = [read(p).decode("utf-8", "replace") for p in paths]
    unread = list(unread_annotations(paths, texts))
    if unread:
        print("%s 没法按用例判：%s。把用例写成单独一行的 `@Test` 加 `fun 名字()`" % (label, "；".join(unread)))
        return False
    earlier = [git(repo.root, "show", "%s:%s" % (before, old)).decode("utf-8", "replace")
               for status, old, _ in changed if status != "A" and old.endswith(".kt")
               and old.startswith(TEST_PREFIXES)]
    cases = changed_cases(earlier, [text for path, text in zip(paths, texts) if path.endswith(".kt")])
    proofs, reasons, states = [], [], {}
    with tempfile.TemporaryDirectory(prefix="msime-red-") as tree:
        extract_base(repo.root, before, tree)
        overlay(tree, changed, read)

        def fix():
            return switch(tree, files_of(repo.root, before), after())

        touched = [path for _, old, new in changed for path in (old, new)]
        for suite in suites:
            outcome = RUNNERS[suite](repo.root, tree, paths, texts, cases, fix, touched)
            unjudged = outcome.unjudged()
            if outcome.code and (unjudged or not outcome.own):
                print(outcome.output[-3000:])
            if unjudged:
                reasons.append("%s %s" % (suite, unjudged))
                continue
            states.update(outcome.states)
            if outcome.own:
                proofs.append("%s 测试在修复前的产品代码上失败（%s）" % (suite, "、".join(sorted(outcome.own))))
            elif outcome.code:
                reasons.append("%s 测试里失败的用例不在本次提交改的测试文件里" % suite)
            else:
                reasons.append("%s 测试在修复前的产品代码上全部通过" % suite)
    green = sorted(case for case, red in states.items() if not red)
    unexplained = [case for case in green if not declared(message, case)]
    if proofs and unexplained:
        reasons = ["这些新增或改动的用例在修复前就通过：%s。守的是不变行为的，把下面的行贴进提交说明并写上理由\n%s"
                   % ("、".join(unexplained), "\n".join("%s %s: <理由>" % (UNCHANGED, case) for case in unexplained))]
    elif proofs and states and len(green) == len(states):
        reasons = ["新增或改动的用例没有一条在修复前失败"]
    elif proofs and (not reasons or all(r.endswith("全部通过") for r in reasons)):
        print("%s 证明成立：%s" % (label, "；".join(proofs)))
        if green:
            print("%s 按提交说明放行的不变行为用例：%s" % (label, "、".join(green)))
        return True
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
            message = git(repo.root, "log", "-1", "--format=%B", commit).decode("utf-8", "replace")
            proofs.append(prove(repo, commit + "^", commit_changes(repo.root, commit),
                                lambda p, c=commit: git(repo.root, "show", "%s:%s" % (c, p)), "提交 " + commit[:9],
                                message, lambda c=commit: files_of(repo.root, c)))
        if not fixes:
            if not os.environ.get("PR_TITLE", "").startswith(FIX_PREFIXES):
                print("跳过：%s 之后没有改动 %s 的 fix 提交" % (base, " 或 ".join(PRODUCT)))
                return 0
            comparison = Comparison(repo, base)
            changes = comparison.changes()
            if not any(path.startswith(PRODUCT_PREFIXES) for _, old, new in changes for path in (old, new)):
                print("本 PR 没有产品代码改动，标题请用 `test`")
                return 1
            message = git(repo.root, "log", "--format=%B", comparison.commit + "..HEAD").decode("utf-8", "replace")
            proofs.append(prove(repo, comparison.commit, changes, repo.bytes, "本 PR", message,
                                lambda: {path: repo.bytes(path) for path in repo.files()}))
    except (GitError, OSError) as error:
        print("无法和基线 %s 比较：%s" % (base, error))
        return 1
    return 0 if all(proofs) else 1


if __name__ == "__main__":
    sys.exit(main())
