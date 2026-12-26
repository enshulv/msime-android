import os
import shutil
import subprocess
import sys
import tempfile
import unittest

TOOLS = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ROOT = os.path.dirname(TOOLS)
sys.path.insert(0, TOOLS)
sys.dont_write_bytecode = True

from checks import run_checks  # noqa: E402
from checks.repo import forget_hook_environment  # noqa: E402

forget_hook_environment()

JAVA = "app/src/main/java/app/msime/android/"
NO_ASSETS = 'max_unknown = 0\n'


def boundaries_for_tests():
    with open(os.path.join(ROOT, "contracts", "boundaries.toml"), encoding="utf-8") as handle:
        graph, limits, _ = handle.read().partition("[[limit]]")
    assert limits, "contracts/boundaries.toml has no [[limit]] section"
    with open(os.path.join(TOOLS, "tests", "legacy_fixture.toml"), encoding="utf-8") as handle:
        return graph + handle.read()


class RepoTest(unittest.TestCase):
    def setUp(self):
        self.root = tempfile.mkdtemp(prefix="msime-check-")
        self.addCleanup(shutil.rmtree, self.root, True)
        self.write("contracts/boundaries.toml", boundaries_for_tests())
        self.write("contracts/assets.toml", NO_ASSETS)
        for path in ("engine/src/session.cpp", "app/src/main/java/app/msime/android/core/MsimeInputService.kt",
                     "app/src/main/java/app/msime/android/ime/KeyDispatch.kt"):
            package = "package app.msime.android.%s\n" % os.path.basename(os.path.dirname(path))
            self.write(path, package if path.endswith(".kt") else "")

    def write(self, path, text):
        target = os.path.join(self.root, path)
        os.makedirs(os.path.dirname(target), exist_ok=True)
        data = text if isinstance(text, bytes) else text.encode("utf-8")
        with open(target, "wb") as handle:
            handle.write(data)

    def kotlin(self, relative, body="", imports=()):
        package = "app.msime.android." + os.path.dirname(relative).replace("/", ".")
        lines = ["package " + package, ""] + ["import " + name for name in imports]
        self.write(JAVA + relative, "\n".join(lines) + "\n" + body + "\n")

    def findings(self, rule=None, **options):
        report = run_checks(self.root, **options)
        return [f for f in report.findings if rule is None or f.rule == rule]

    def assertBlocked(self, rule, needle="", **options):
        found = self.findings(rule, **options)
        self.assertTrue(found, "%s 应当拦下，实际没有任何发现" % rule)
        text = "\n".join(str(f) for f in found)
        self.assertIn(needle, text)
        for finding in found:
            self.assertTrue(finding.path and finding.problem and finding.fix, "报错要写文件、违反什么、正确写法")

    def assertClean(self, **options):
        found = self.findings(**options)
        self.assertEqual([], [str(f) for f in found])

    def git(self, *args):
        subprocess.run(
            ["git", "-C", self.root, "-c", "user.name=t", "-c", "user.email=t@example.invalid",
             "-c", "core.autocrlf=false", "-c", "core.hooksPath=" + os.devnull] + list(args),
            check=True, capture_output=True)

    def commit_base(self):
        self.git("init", "-q", "-b", "main")
        self.git("add", "-A")
        self.git("commit", "-q", "-m", "chore: base", "--allow-empty")
        refs = os.path.join(self.root, ".git", "refs", "heads")
        shutil.copy(os.path.join(refs, "main"), os.path.join(refs, "base"))
