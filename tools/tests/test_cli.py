import json
import os
import shutil
import subprocess
import sys
import tempfile
import unittest

from support import JAVA, TOOLS, RepoTest

import check_pr  # noqa: E402
import format_check  # noqa: E402
from checks.repo import Comparison, Repo  # noqa: E402

CHECK = os.path.join(TOOLS, "check.py")


class BaseComparisonTest(RepoTest):
    def setUp(self):
        super().setUp()
        self.write("engine/src/session.cpp", "int a = 1;\n")
        self.write("tests/t.cpp", "int t;\n")
        self.commit_base()

    def test_code_change_without_tests_is_blocked(self):
        self.write("engine/src/session.cpp", "int a = 2;\n")
        self.assertBlocked("tests", "session.cpp", base="base")

    def test_comment_and_layout_only_change_passes(self):
        self.write("engine/src/session.cpp", "// note\nint  a =\n    1;\n")
        self.assertClean(base="base")

    def rewrite_contract(self, old, new):
        path = os.path.join(self.root, "contracts/boundaries.toml")
        with open(path, encoding="utf-8") as handle:
            text = handle.read()
        self.assertIn(old, text)
        self.write("contracts/boundaries.toml", text.replace(old, new, 1))

    def test_raising_unknown_license_ceiling_is_blocked(self):
        self.write("contracts/assets.toml", "max_unknown = 3\n")
        self.assertBlocked("ratchet", "max_unknown", base="base")

    def test_mode_only_change_of_a_test_file_is_not_a_test_change(self):
        self.git("update-index", "--chmod=+x", "tests/t.cpp")
        self.git("commit", "-q", "-m", "chore: mode only")
        self.write("engine/src/session.cpp", "int a = 2;\n")
        self.assertBlocked("tests", "session.cpp", base="base")

    def test_unresolvable_base_is_an_error_not_a_pass(self):
        self.assertBlocked("tests", "no-such-ref", base="no-such-ref")


class HookTest(RepoTest):
    def hook(self, payload):
        data = payload if isinstance(payload, str) else json.dumps(payload)
        return subprocess.run([sys.executable, "-B", CHECK, "--hook", "--root", self.root],
                              input=data.encode("utf-8"), capture_output=True)

    def test_violation_in_edited_file_exits_2_on_stderr(self):
        self.write(JAVA + "panels/中文.java", "class A {}\n")
        result = self.hook({"tool_name": "Write", "tool_input": {"file_path": os.path.join(self.root, JAVA + "panels/中文.java")}})
        self.assertEqual(2, result.returncode, result.stderr)
        self.assertIn("中文.java", result.stderr.decode("utf-8"))


BODY = """## 改了什么
简繁切换后候选立即更新。

## 归属
无

## 验证
`tools/gate.sh` 通过。
- [ ] 真机

## 独立审查
另一个代理审过，0 条阻断。

## 已知限制
无
"""


class PullRequestTest(unittest.TestCase):
    def test_complete_pull_request_passes(self):
        self.assertEqual([], check_pr.check_pr("fix(engine): 候选立即更新", BODY))

    def test_bad_title_is_blocked(self):
        self.assertIn("标题", "".join(check_pr.check_pr("更新代码", BODY)))

    def test_every_missing_section_is_named(self):
        text = "".join(check_pr.check_pr("fix(engine): x", "修了一个问题"))
        for name in ("改了什么", "归属", "验证", "独立审查", "已知限制"):
            self.assertIn(name, text)

    def test_ai_markers_are_blocked(self):
        for marker in ("Co-Authored-By: A <a@example.invalid>", "🤖 Generated with [Claude Code](https://x)",
                       "Generated with Codex", "https://claude.ai/code/session_01abc", "Claude-Session: x"):
            self.assertIn("AI", "".join(check_pr.check_pr("fix: x", BODY + marker + "\n")), marker)

    def test_commit_messages(self):
        self.assertEqual([], check_pr.check_commit_message("feat(app): 加入面板\n\n正文\n# Co-Authored-By: x\n"))
        for ok in ("Merge branch 'main' into x\n", "Revert \"feat: x\"\n", "fixup! feat: x\n"):
            self.assertEqual([], check_pr.check_commit_message(ok), ok)
        self.assertTrue(check_pr.check_commit_message("update\n"))
        self.assertTrue(check_pr.check_commit_message("feat: x\n\nCo-authored-by: Claude <a@example.invalid>\n"))


if __name__ == "__main__":
    unittest.main()


class FormatSelectionTest(RepoTest):
    def test_only_files_whose_content_changed_are_format_checked(self):
        self.write("engine/src/session.cpp", "int a;\n")
        self.write("engine/src/capi.cpp", "int b;\n")
        self.commit_base()
        self.git("update-index", "--chmod=+x", "engine/src/session.cpp")
        self.git("commit", "-q", "-m", "chore: mode only")
        self.write("engine/src/capi.cpp", "int b = 1;\n")
        self.write("engine/src/utf8.cpp", "int c;\n")
        repo = Repo(self.root)
        self.assertEqual(["engine/src/capi.cpp", "engine/src/utf8.cpp"],
                         format_check.changed_files(repo, Comparison(repo, "base")))


class HookEnvironmentTest(unittest.TestCase):
    def test_self_tests_inside_a_git_hook_do_not_touch_the_outer_repository(self):
        decoy = tempfile.mkdtemp(prefix="msime-decoy-")
        self.addCleanup(shutil.rmtree, decoy, True)
        index = os.path.join(decoy, "index")
        environment = dict(os.environ, GIT_DIR=os.path.join(decoy, "git"), GIT_INDEX_FILE=index, GIT_WORK_TREE=decoy)
        result = subprocess.run(
            [sys.executable, "-B", "-m", "unittest",
             "test_cli.FormatSelectionTest.test_only_files_whose_content_changed_are_format_checked"],
            cwd=os.path.join(TOOLS, "tests"), env=environment, capture_output=True)
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertEqual([], os.listdir(decoy))
