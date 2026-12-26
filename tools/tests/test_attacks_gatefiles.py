import os
import shutil
import subprocess
import sys
import tempfile
import textwrap
import unittest

from realrepo import JAVA, NET, RealRepoTest

B = "contracts/boundaries.toml"
PRODUCT_FILE = "engine/src/learning/selection.cpp"
TEST_FILE = "tests/learning/pin_test.cpp"
NOOP = "app/src/test/kotlin/NoopTest.kt"
SHELL = shutil.which("bash") if os.name != "nt" else None


class GateScopeTest(RealRepoTest):
    def product_change(self):
        self.replace(PRODUCT_FILE, "kAddedWordWeight = 10", "kAddedWordWeight = 1")
        self.append(TEST_FILE, "\nstatic void extra() { CHECK(true); }\n")

    def blocked_with_product(self, path, old, new):
        self.replace(path, old, new)
        self.product_change()
        self.assertBlocked("gate-scope", path)

    def test_check_disabled(self):
        self.blocked_with_product("tools/checks/run.py", "        apis.check(repo, layout, selected, report)\n", "")

    def test_ci_gutted(self):
        self.blocked_with_product(".github/workflows/ci.yml", "needs: [scope, engine, sanitize, checks, android, unit]",
                                  "needs: [engine]")

    def test_lint_silenced(self):
        self.blocked_with_product("app/lint.xml", "<lint>", '<lint>\n    <issue id="all" severity="ignore" />')

    def test_ktlint_disabled(self):
        self.append(".editorconfig", "ktlint = disabled\n")
        self.product_change()
        self.assertBlocked("gate-scope", ".editorconfig")

    def test_hook_and_format_config(self):
        self.append(".githooks/pre-push", "exit 0\n")
        self.append(".clang-format", "DisableFormat: true\n")
        self.product_change()
        self.assertBlocked("gate-scope", ".githooks/pre-push")
        self.assertBlocked("gate-scope", ".clang-format")

    def test_gate_only_change_passes(self):
        self.append(".editorconfig", "# note\n")
        self.append("tools/checks/run.py", "\n")
        self.assertClean()

    def test_tightening_alongside_product_code_passes(self):
        self.replace("app/lint.xml", '    <issue id="MissingPermission">\n        <ignore regexp="input[/\\\\]InputFeedbacks\\.(java|kt)" />\n    </issue>\n', "")
        self.replace(B, "max = 3", "max = 2")
        path = JAVA + "core/MsimeInputService.kt"
        self.write(path, self.read(path).replace("finishComposingText()", "toString()", 1))
        self.product_change()
        self.assertClean()

    def test_regenerated_files_may_accompany_the_generator(self):
        self.append("tools/generate_settings.py", "\n")
        self.append("engine/include/msime/options.h", "\n")
        self.assertFalse([f for f in self.report().findings if f.rule == "gate-scope"])

    def test_dictionary_build_tools_ship_with_the_engine(self):
        self.write("tools/dictionary/build.py", "VERSION = 2\n")
        self.product_change()
        self.assertClean()

    def test_other_tools_stay_gate_files(self):
        self.write("tools/dictionary_check.py", "VERSION = 2\n")
        self.write("tools/build_dict.py", "VERSION = 2\n")
        self.product_change()
        self.assertBlocked("gate-scope", "tools/dictionary_check.py")
        self.assertBlocked("gate-scope", "tools/build_dict.py")

    def test_dictionary_build_tools_do_not_ride_with_gate_changes(self):
        self.write("tools/dictionary/build.py", "VERSION = 2\n")
        self.append(".editorconfig", "# note\n")
        self.assertBlocked("gate-scope", ".editorconfig")

    def test_first_introduction_is_skipped_and_said_so(self):
        self.git("rm", "-q", "-r", "tools", ".github")
        self.git("commit", "-q", "-m", "chore: no gates")
        self.git("branch", "-f", "nogates")
        self.git("checkout", "-q", "base", "--", "tools", ".github")
        self.product_change()
        report = self.report("nogates")
        self.assertFalse([f for f in report.findings if f.rule == "gate-scope"])
        self.assertTrue(any("没有闸门" in n for n in report.notes), report.notes)


@unittest.skipUnless(SHELL, "CI 的步骤用 bash 跑")
class BaseVersionOfTheChecksTest(RealRepoTest):
    def base_step(self):
        lines = self.read(".github/workflows/ci.yml").split("\n")
        start = next(i for i, line in enumerate(lines) if "checks from the base branch" in line)
        run = next(i for i in range(start, len(lines)) if lines[i].strip() == "run: |")
        indent = len(lines[run]) - len(lines[run].lstrip())
        body = []
        for line in lines[run + 1:]:
            if line.strip() and len(line) - len(line.lstrip()) <= indent:
                break
            body.append(line)
        return textwrap.dedent("\n".join(body))

    def run_step(self, script):
        with tempfile.TemporaryDirectory() as temp:
            environment = dict(os.environ, BASE="base", RUNNER_TEMP=temp, GITHUB_WORKSPACE=self.root)
            return subprocess.run([SHELL, "-e", "-c", script], cwd=self.root, env=environment, capture_output=True)

    def test_base_checks_still_bite_when_the_branch_removes_one(self):
        script = self.base_step()
        self.replace("tools/checks/run.py", "        apis.check(repo, layout, selected, report)\n", "")
        self.write(JAVA + "panels/Uploader.kt", NET % "app.msime.android.panels")
        self.write(NOOP, "class NoopTest\n")
        result = self.run_step(script)
        self.assertEqual(1, result.returncode, result.stdout + result.stderr)
        self.assertIn("panels/Uploader.kt", result.stdout.decode("utf-8"))


if __name__ == "__main__":
    unittest.main()
