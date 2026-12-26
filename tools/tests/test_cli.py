import json
import os
import shutil
import subprocess
import sys
import tempfile
import unittest

from realrepo import RealRepoTest
from support import JAVA, TOOLS, RepoTest, run_checks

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

    def test_new_untracked_code_without_tests_is_blocked(self):
        self.write("engine/src/providers/x.cpp", "int x;\n")
        self.assertBlocked("tests", "providers/x.cpp", base="base")

    def test_code_change_with_tests_passes(self):
        self.write("engine/src/session.cpp", "int a = 2;\n")
        self.write("tests/t.cpp", "int t = 2;\n")
        self.assertClean(base="base")

    def test_comment_and_layout_only_change_passes(self):
        self.write("engine/src/session.cpp", "// note\nint  a =\n    1;\n")
        self.assertClean(base="base")

    def test_pure_move_passes(self):
        os.makedirs(os.path.join(self.root, "engine/src/session"))
        os.replace(os.path.join(self.root, "engine/src/session.cpp"),
                   os.path.join(self.root, "engine/src/session/session.cpp"))
        self.assertClean(base="base")

    def test_docs_only_change_passes(self):
        self.write("docs/a.md", "x\n")
        self.assertClean(base="base")

    def rewrite_contract(self, old, new):
        path = os.path.join(self.root, "contracts/boundaries.toml")
        with open(path, encoding="utf-8") as handle:
            text = handle.read()
        self.assertIn(old, text)
        self.write("contracts/boundaries.toml", text.replace(old, new, 1))

    def test_raising_a_ceiling_is_blocked(self):
        self.write("engine/src/session.cpp", "int a = 2;\n")
        self.write("tests/t.cpp", "int t = 2;\n")
        self.rewrite_contract("max_lines = 500", "max_lines = 900")
        self.assertBlocked("ratchet", "Session", base="base")

    def test_lowering_a_ceiling_passes(self):
        self.rewrite_contract("max_lines = 500", "max_lines = 400")
        self.assertClean(base="base")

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

    def test_other_files_are_not_reported(self):
        self.write(JAVA + "panels/Bad.java", "class A {}\n")
        self.write("docs/a.md", "ok\n")
        result = self.hook({"tool_input": {"file_path": os.path.join(self.root, "docs/a.md")}})
        self.assertEqual(0, result.returncode, result.stderr)

    def test_apply_patch_paths_are_read(self):
        self.write("docs/a.md", "[x](gone.md)\n")
        patch = "*** Begin Patch\n*** Update File: docs/a.md\n@@\n+[x](gone.md)\n*** End Patch\n"
        for tool_input in ({"command": patch}, {"input": patch}, {"command": ["apply_patch", patch]}):
            result = self.hook({"tool_name": "apply_patch", "cwd": self.root, "tool_input": tool_input})
            self.assertEqual(2, result.returncode, (tool_input, result.stderr))

    def test_unreadable_input_is_let_through(self):
        for payload in ("not json", "", "[1]", {"tool_input": None}, {"tool_input": {"file_path": 3}}):
            self.assertEqual(0, self.hook(payload).returncode, payload)

    def test_file_outside_the_repository_is_ignored(self):
        result = self.hook({"tool_input": {"file_path": os.path.abspath(__file__)}})
        self.assertEqual(0, result.returncode, result.stderr)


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

    def test_title_without_scope_passes(self):
        self.assertEqual([], check_pr.check_pr("docs: 说明词库来源", BODY))

    def test_bad_title_is_blocked(self):
        self.assertIn("标题", "".join(check_pr.check_pr("更新代码", BODY)))

    def test_every_missing_section_is_named(self):
        text = "".join(check_pr.check_pr("fix(engine): x", "修了一个问题"))
        for name in ("改了什么", "归属", "验证", "独立审查", "已知限制"):
            self.assertIn(name, text)

    def test_untouched_template_is_blocked(self):
        with open(os.path.join(TOOLS, "..", ".github", "pull_request_template.md"), encoding="utf-8") as handle:
            template = handle.read()
        text = "".join(check_pr.check_pr("fix(engine): x", template))
        for name in check_pr.SECTIONS:
            self.assertIn(name, text)

    def test_section_with_only_a_comment_is_empty(self):
        body = BODY.replace("## 归属\n无", "## 归属\n<!-- 新增了哪些状态 -->")
        self.assertIn("归属", "".join(check_pr.check_pr("fix: x", body)))

    def test_ai_markers_are_blocked(self):
        for marker in ("Co-Authored-By: A <a@example.invalid>", "🤖 Generated with [Claude Code](https://x)",
                       "Generated with Codex", "https://claude.ai/code/session_01abc", "Claude-Session: x"):
            self.assertIn("AI", "".join(check_pr.check_pr("fix: x", BODY + marker + "\n")), marker)

    def test_prose_about_generation_passes(self):
        body = BODY + "键名文件由脚本 generated with `tools/generate_settings.py`，Claude 与 Codex 的配置都指过去。\n"
        self.assertEqual([], check_pr.check_pr("fix: x", body))

    def test_commit_messages(self):
        self.assertEqual([], check_pr.check_commit_message("feat(app): 加入面板\n\n正文\n# Co-Authored-By: x\n"))
        for ok in ("Merge branch 'main' into x\n", "Revert \"feat: x\"\n", "fixup! feat: x\n"):
            self.assertEqual([], check_pr.check_commit_message(ok), ok)
        self.assertTrue(check_pr.check_commit_message("update\n"))
        self.assertTrue(check_pr.check_commit_message("feat: x\n\nCo-authored-by: Claude <a@example.invalid>\n"))


class GateBaseChecksTest(RealRepoTest):
    def run_gate(self, expression):
        probe = "import sys; sys.path.insert(0, 'tools'); import subprocess, gate; " + expression
        return subprocess.run([sys.executable, "-B", "-c", probe], cwd=self.root, capture_output=True,
                              env=dict(os.environ, PYTHONUTF8="1", GATE_BASE="base"))

    def test_the_base_version_of_the_checks_judges_this_tree(self):
        self.replace("tools/checks/dependencies.py", "yield source.line_of(text, offset), target", "continue")
        self.write(JAVA + "settings/Probe.kt",
                   "package app.msime.android.settings\n\nimport app.msime.android.ime.Anything\n\nclass Probe(val a: Anything)\n")
        found = self.run_gate("sys.exit(subprocess.run(gate.base_checks('base')).returncode)")
        self.assertNotEqual(0, found.returncode)
        self.assertIn("[dependency]", (found.stdout + found.stderr).decode("utf-8", "replace"))

    def test_both_gate_modes_run_it(self):
        found = self.run_gate("print(all('基线版本的检查' in [n for n, _ in gate.steps(q)] for q in (True, False)))")
        self.assertEqual("True", found.stdout.decode().strip(), found.stderr.decode("utf-8", "replace"))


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
