import json
import os
import subprocess
import unittest

from support import ROOT, RepoTest

from check_pr import check_changes  # noqa: E402

UI = "app/src/main/java/app/msime/android/keyboard/Panel.kt"
SPEC = "docs/features/keyboard.md"
CONTRACT = "contracts/settings/clipboard.toml"
TEST = "app/src/test/kotlin/app/msime/android/keyboard/PanelTest.kt"
TITLE = "fix(app): x"
SPEC_TEXT = """# 键盘

管辖代码：`app/src/main/java/app/msime/android/keyboard/`

| 键 | 默认 |
|---|---|
| `android.clipboard_limit` | 50 |
| `android.planned` | 开 |

按钮写「清空历史」。
"""


def setting(default=50, extra=""):
    return '[[setting]]\nkey = "android.clipboard_limit"\ndefault = %s\ntitle = "历史容量"\n%s' % (default, extra)


def another(key):
    return '[[setting]]\nkey = "%s"\ndefault = true\ntitle = "开关"\n' % key


class CouplingTest(RepoTest):
    def setUp(self):
        super().setUp()
        with open(os.path.join(ROOT, ".github", "context.toml"), encoding="utf-8") as handle:
            self.write(".github/context.toml", handle.read())
        self.write(SPEC, SPEC_TEXT)
        self.write(CONTRACT, setting())
        self.write(UI, 'val title = "清空历史"\n')
        self.write(TEST, "assertEquals(50, history.size)\n")
        self.write("tests/golden/expected/wubi.txt", "a\n")
        self.commit_base()

    def problems(self, body="", title=TITLE):
        return check_changes(self.root, "base", body, title)

    def context_problems(self, body=""):
        return [p for p in self.problems(body) if "规格" in p]

    def test_a_host_pattern_in_a_specification_writes_no_setting_down(self):
        self.write(SPEC, SPEC_TEXT + "\nS3 按实际请求的主机算来源：虚拟主机风格是 `<bucket>.<endpoint 主机>`。\n")
        self.commit_base()
        self.write(CONTRACT, setting(extra=another("android.surprise")))
        self.assertIn("android.surprise", self.problems()[0])

    def test_a_setting_the_specification_already_describes_needs_nothing(self):
        self.write(CONTRACT, setting(extra=another("android.planned")))
        self.assertEqual([], self.problems())

    def test_a_setting_no_specification_writes_down_is_blocked(self):
        self.write(CONTRACT, setting(extra=another("android.surprise")))
        self.assertIn("android.surprise", self.problems()[0])

    def test_a_stale_default_is_reported_with_its_line(self):
        self.write(CONTRACT, setting(default=100))
        self.assertIn(SPEC + ":7", self.problems()[0])
        self.assertEqual([], self.problems(body="文档：不需要，规格记的是发布版的旧值"))
        self.write(SPEC, SPEC_TEXT.replace("| 50 |", "| 100 |"))
        self.assertEqual([], self.problems())

    def test_quoted_interface_text_that_is_gone_is_reported_with_its_line(self):
        self.write(UI, 'val title = "清除记录"\n')
        self.assertIn(SPEC + ":10", self.problems()[0])

    def test_changed_expectations_are_left_to_the_expected_file_rule(self):
        self.write(TEST, "assertEquals(100, history.size)\n")
        self.write("tests/golden/expected/wubi.txt", "b\n")
        self.assertEqual([], self.context_problems())


class ReferenceTest(RepoTest):
    def setUp(self):
        super().setUp()
        self.write(".github/context.toml", "[references]\n")

    def note(self, text):
        self.write(".agents/notes/implemented/a.md", "# a\n\n状态：implemented\n\n" + text + "\n")
        return "\n".join(str(f) for f in self.findings("docs-fact"))

    def test_platform_and_library_names_need_no_declaration(self):
        self.assertEqual("", self.note(
            "不用 `WorkManager`、`PopupWindow`、`Dispatchers.IO`、`ViewTreeObserver.OnGlobalLayoutListener`、"
            "`HIDE_WINDOW_GAINED_FOCUS_WITHOUT_EDITOR`、`GitHub`、`sqlite3.h`、`std::string_view`、`SharedPreferences`。"))

    def test_an_unknown_name_is_reported_with_the_line_to_copy(self):
        found = self.note("`plannedThing` 负责。")
        self.assertIn("<!-- 不在本仓：plannedThing -->", found)
        self.assertNotIn("组织仓", found)

    def test_a_snapshot_mark_only_works_in_the_archive(self):
        self.assertIn("plannedThing", self.note("<!-- 仓外快照：x@1234567 -->\n`plannedThing`"))


class BaselineRatchetTest(RepoTest):
    def setUp(self):
        super().setUp()
        self.write(".github/context.toml", "[references]\n")
        self.write("docs/a.md", "# a\n")
        self.commit_base()
        self.write("docs/a.md", "# a\n\n`typoName`\n")
        entry = {"kind": "fact", "file": "docs/a.md", "target": "typoName", "reason": "x"}
        self.write(".github/context-baseline.json", json.dumps({"violations": [entry]}))

    def test_a_new_entry_against_the_base_is_refused(self):
        self.assertBlocked("docs-fact", "只准变少", base="base")


if __name__ == "__main__":
    unittest.main()
