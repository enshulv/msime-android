import os
import unittest

from realrepo import JAVA, RealRepoTest

import check_pr  # noqa: E402

SELECTION = "engine/src/learning/selection.cpp"
PIN = "tests/learning/pin_test.cpp"
SERVICE = JAVA + "core/MsimeInputService.kt"
NOOP = "app/src/test/kotlin/NoopTest.kt"
GOLDEN = "tests/golden/expected/other.txt"
BODY = "## 改了什么\n换\n\n## 归属\n无\n\n## 验证\n跑过\n%s\n## 独立审查\n审过\n\n## 已知限制\n无\n"


class BehaviourNeedsTestsTest(RealRepoTest):
    def change(self):
        self.replace(SELECTION, "kAddedWordWeight = 10", "kAddedWordWeight = 1")

    def test_deleting_a_test_file_does_not_count(self):
        self.change()
        self.remove(PIN)
        self.assertBlocked("tests", "selection.cpp")
        self.assertBlocked("tests", "pin_test.cpp")

    def test_blank_line_in_a_test_does_not_count(self):
        self.change()
        self.append(PIN, "\n// note\n")
        self.assertBlocked("tests", "selection.cpp")

    def test_dropping_assertions_is_reported(self):
        self.change()
        text = self.read(PIN)
        start = text.index("CHECK(")
        self.write(PIN, text[:start] + "(void)(" + text[start + len("CHECK("):])
        self.assertBlocked("tests", "断言")

    def test_trailing_space_inside_a_string_is_a_behaviour_change(self):
        self.replace(SERVICE, '"$lastEnglishPunctuation "', '"$lastEnglishPunctuation"')
        self.assertBlocked("tests", "MsimeInputService")

    def test_moving_a_test_file_keeps_its_assertions(self):
        self.change()
        os.replace(self.path(PIN), self.path("tests/learning/pinned_test.cpp"))
        self.append("tests/learning/pinned_test.cpp", "\nstatic void extra() { CHECK(true); }\n")
        self.assertClean()


class EditorWriteTest(RealRepoTest):
    def panel(self, body):
        self.write(JAVA + "panels/Sneaky.kt",
                   "package app.msime.android.panels\n\nimport android.view.inputmethod.InputConnection\n\n" + body + "\n")
        self.write(NOOP, "class NoopTest\n")

    def test_receiver_named_editor_or_gateway_is_not_exempt(self):
        for name in ("editor", "gateway"):
            self.panel("fun write(%s: InputConnection, text: String) {\n    %s.commitText(text, 1)\n}" % (name, name))
            self.assertBlocked("api", "commitText")

    def test_implicit_receiver(self):
        self.panel("fun write(ic: InputConnection, text: String) = with(ic) { commitText(text, 1) }")
        self.assertBlocked("api", "commitText")

    def test_call_through_the_gateway_type_passes(self):
        self.panel("class P(private val out: EditorGateway) {\n    fun bind(ic: InputConnection?) = Unit\n\n"
                   "    fun write(text: String) = out.commitText(text)\n}")
        self.assertClean()


class ExpectedFilesTest(RealRepoTest):
    def test_changed_golden_files_are_listed(self):
        self.append(GOLDEN, "x\n")
        self.assertTrue(any(GOLDEN in n for n in self.report().notes), self.report().notes)

    def test_pull_request_must_say_why_expectations_changed(self):
        self.append(GOLDEN, "x\n")
        problems = "".join(check_pr.check_changes(self.root, "base", BODY % ""))
        self.assertIn("期望文件改动", problems)
        self.assertEqual([], check_pr.check_changes(self.root, "base", BODY % "期望文件改动：排序规则改了\n"))

    def test_pull_request_must_name_new_dependencies(self):
        self.replace("contracts/dependencies.toml", "dependencies = [",
                     "dependencies = [\n  'testImplementation(\"org.example:mock:1.0\")',")
        self.assertIn("org.example:mock", "".join(check_pr.check_changes(self.root, "base", BODY % "")))
        self.assertEqual([], check_pr.check_changes(self.root, "base", BODY % "新增依赖：org.example:mock:1.0\n"))


if __name__ == "__main__":
    unittest.main()
