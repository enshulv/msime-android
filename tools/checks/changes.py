import re

from checks import file_length, gradle, ratchet, scope, source
from checks.repo import Comparison, GitError

_PRODUCT = ("engine/src/", "engine/include/", "app/src/main/")
_CODE = (".c", ".cc", ".cpp", ".h", ".hpp", ".inc", ".kt", ".java")


def check(repo, base, report):
    try:
        comparison = Comparison(repo, base)
        changes = comparison.changes()
    except (GitError, OSError) as error:
        report.add("tests", ".", "无法和基线 %s 比较：%s" % (base, error),
                   "传一个本地存在且和当前分支有共同祖先的引用；CI 里用 fetch-depth: 0")
        return
    _note_new_dependencies(repo, comparison, report)
    _note_expected(changes, report)
    _check_tests(repo, comparison, changes, report)
    ratchet.check(repo, comparison, changes, report)
    file_length.check(repo, comparison, changes, report)


def _note_new_dependencies(repo, comparison, report):
    if repo.exists(gradle.REGISTRY):
        for line in gradle.added(comparison.before(gradle.REGISTRY), repo.text(gradle.REGISTRY)):
            report.note("本次新增构建依赖登记（PR 正文要写明依据）：" + line)


def _normalized(text):
    return source.tokens(text)


_ASSERTION = re.compile(r"\b(?:CHECK\w*|REQUIRE\w*|EXPECT\w*|ASSERT\w*|assert\w*|fail)\s*\(")


def _assertions(text):
    return len(_ASSERTION.findall(source.code_only(text))) if text else 0


_TEST_SOURCES = (".cpp", ".h", ".kt", ".java", ".py")


def _test_changes(repo, comparison, changes):
    meaningful, deleted, balance = False, [], 0
    for status, old, path in changes:
        if not (old.startswith(scope.TEST_ROOTS) or path.startswith(scope.TEST_ROOTS)):
            continue
        before = None if status == "A" else comparison.before(old)
        after = repo.text(path) if status != "D" and repo.exists(path) else None
        balance += _assertions(after) - _assertions(before)
        if after is None:
            deleted.append(old)
        elif not (path.endswith(_TEST_SOURCES) or path.startswith(scope.EXPECTED_ROOTS)):
            continue
        elif before is None or _meaning(path, before) != _meaning(path, after):
            meaningful = meaningful or status != "R" or before != after
    return meaningful, deleted, balance


def _meaning(path, text):
    return text if path.startswith(scope.EXPECTED_ROOTS) else _normalized(text)


def _check_tests(repo, comparison, changes, report):
    meaningful, deleted, balance = _test_changes(repo, comparison, changes)
    if balance < 0:
        for path in deleted or [p for _, _, p in changes if p.startswith(scope.TEST_ROOTS)]:
            report.add("tests", path, "测试被删掉或削弱，断言净减少 %d 处" % -balance,
                       "把断言补回来，或挪到别的测试文件里；过时的测试单独开 PR 删并写明原因")
    if meaningful and balance >= 0:
        return
    removed = [_normalized(comparison.before(old) or "") for status, old, _ in changes if status == "D"]
    for status, old, path in changes:
        if status == "D" or not path.startswith(_PRODUCT) or not path.endswith(_CODE):
            continue
        after = _normalized(repo.text(path)) if repo.exists(path) else None
        before = comparison.before(old) if status != "A" else None
        if after in removed or (before is not None and _normalized(before) == after):
            continue
        report.add("tests", path, "改了产品代码，但没有新增或改动任何测试的内容",
                   "改行为的代码带测试：引擎写在 tests/，Android 写在 app/src/test/；"
                   "重构用同一份输入对照新旧行为，对照用例一起提交")


def _note_expected(changes, report):
    for path in scope.expected_changes(changes):
        report.note("期望文件有改动（PR 正文「验证」一节要写「期望文件改动：原因」）：" + path)
