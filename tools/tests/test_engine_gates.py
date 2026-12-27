import os
import shutil
import subprocess
import sys
import tempfile
import unittest

from support import ROOT, TOOLS, RepoTest

import changed_coverage  # noqa: E402
import engine_build  # noqa: E402


def find_shell():
    shell = shutil.which("bash")
    if not shell or "system32" in shell.lower() or not shutil.which("g++") or not shutil.which("git"):
        return None
    return shell


SHELL = find_shell()

RUNNER = """#!/usr/bin/env bash
set -e
cd "$(dirname "$0")"
mkdir -p build
g++ -std=c++17 test.cpp ../engine/src/*.cpp -o build/test_engine
./build/test_engine
"""
PRODUCT = "int twice(int v) {\n    return v + v + 1;\n}\n"
FIXED = "int twice(int v) {\n    return v + v;\n}\n"
CHECK = ('#include <cstdio>\n#define CHECK(c) do { if (!(c)) { std::printf("FAIL %s:%d\\n", __FILE__, __LINE__); '
         'return 1; } } while (0)\n')
BITING = CHECK + "int twice(int);\nint main() { CHECK(twice(2) == 4); return 0; }\n"
HOLLOW = "int twice(int);\nint main() { twice(2); return 0; }\n"


class CoverageLogicTest(unittest.TestCase):
    def test_changed_lines_are_read_from_a_unified_diff(self):
        diff = ("diff --git a/engine/src/a.cpp b/engine/src/a.cpp\n--- a/engine/src/a.cpp\n+++ b/engine/src/a.cpp\n"
                "@@ -1 +1,3 @@\n+a\n+b\n+c\n@@ -9,2 +11,0 @@\n-x\n-y\n@@ -20 +20 @@\n-q\n+r\n")
        self.assertEqual({"engine/src/a.cpp": {1, 2, 3, 20}}, changed_coverage.changed_lines(diff))

    def test_only_executable_lines_count(self):
        ratio, missed = changed_coverage.evaluate({"a.cpp": {1, 2, 3, 4}}, {"a.cpp": {1: 5, 2: 0, 3: 1}})
        self.assertEqual({"a.cpp": [2]}, missed)
        self.assertAlmostEqual(2 / 3, ratio)

    def test_nothing_executable_passes(self):
        self.assertEqual((1.0, {}), changed_coverage.evaluate({"a.h": {1}}, {"a.h": {}}))


class CopiedTreeTest(unittest.TestCase):
    def test_copied_tree_can_run_the_settings_generator(self):
        with tempfile.TemporaryDirectory(prefix="msime-copy-") as tree:
            engine_build.copy_tree(ROOT, tree)
            result = subprocess.run([sys.executable, "-B", os.path.join(tree, "tools", "generate_settings.py"), "--check"],
                                    capture_output=True)
            self.assertEqual(0, result.returncode, result.stdout + result.stderr)

    def test_copied_tree_can_run_the_notice_tests(self):
        with tempfile.TemporaryDirectory(prefix="msime-copy-") as tree:
            engine_build.copy_tree(ROOT, tree)
            tests = os.path.join(tree, "tools", "dictionary", "tests")
            result = subprocess.run([sys.executable, "-B", "-m", "unittest", "discover", "-s", tests, "-t", tests,
                                     "-p", "test_notice.py"], capture_output=True)
            self.assertEqual(0, result.returncode, result.stdout + result.stderr)


FAILED = '<failure message="x"/>'


@unittest.skipUnless(SHELL, "需要 bash、g++ 和 git")
class EngineGateTest(RepoTest):
    def setUp(self):
        super().setUp()
        self.write("engine/src/session.cpp", PRODUCT)
        self.write("tests/run_tests.sh", RUNNER)
        self.write("tests/test.cpp", HOLLOW)
        self.commit_base()

    def prove_red(self, title="fix: twice"):
        environment = dict(os.environ, MSIME_ROOT=self.root.replace("\\", "/"), PR_TITLE=title, PYTHONIOENCODING="utf-8")
        return subprocess.run([SHELL, os.path.join(TOOLS, "prove_red.sh").replace("\\", "/"), "base"],
                              capture_output=True, env=environment)

    def commit(self, subject, files):
        for path, text in files.items():
            self.write(path, text)
        self.git("add", "-A")
        self.git("commit", "-q", "-m", subject)

    def assertSkipped(self, result):
        self.assertEqual(0, result.returncode, result.stdout + result.stderr)
        self.assertIn("跳过", result.stdout.decode("utf-8"))

    def test_fix_that_only_touches_tools_does_not_trigger(self):
        self.commit("fix(gates): a tool", {"tools/x.py": "x = 1\n", "tests/test.cpp": "// changed\n" + HOLLOW})
        self.assertSkipped(self.prove_red(title=""))

    def test_change_without_a_fix_commit_is_skipped(self):
        self.commit("refactor: rename", {"engine/src/session.cpp": PRODUCT + "int added() { return 1; }\n"})
        self.assertSkipped(self.prove_red(title="refactor: rename"))

    def test_refactor_before_the_fix_does_not_hide_the_red(self):
        self.commit("refactor: add an entry point", {"engine/src/session.cpp": PRODUCT + "int added() { return 1; }\n"})
        uses_both = CHECK + "int added();\nint twice(int);\nint main() { CHECK(added() == 1 && twice(2) == 4); return 0; }\n"
        self.commit("fix: double", {"engine/src/session.cpp": FIXED + "int added() { return 1; }\n",
                                    "tests/test.cpp": uses_both})
        result = self.prove_red(title="")
        self.assertEqual(0, result.returncode, result.stdout + result.stderr)
        self.assertIn("证明成立", result.stdout.decode("utf-8"))

    def test_fix_whose_tests_pass_on_the_old_code_is_blocked(self):
        self.commit("fix: double", {"engine/src/session.cpp": FIXED, "tests/test.cpp": "// changed\n" + HOLLOW})
        result = self.prove_red(title="")
        self.assertEqual(1, result.returncode, result.stdout + result.stderr)

    def test_new_test_that_fails_on_base_code_passes_the_gate(self):
        self.write("engine/src/session.cpp", FIXED)
        self.write("tests/test.cpp", BITING)
        result = self.prove_red()
        self.assertEqual(0, result.returncode, result.stdout + result.stderr)

    def test_new_test_that_passes_on_base_code_is_blocked(self):
        self.write("engine/src/session.cpp", FIXED)
        self.write("tests/test.cpp", "// changed\n" + HOLLOW)
        result = self.prove_red()
        self.assertEqual(1, result.returncode, result.stdout + result.stderr)

    def test_test_that_does_not_compile_on_base_is_not_proof(self):
        self.write("engine/src/session.cpp", FIXED + "int added() { return 1; }\n")
        self.write("tests/test.cpp", "int added();\nint main() { return added() == 1 ? 0 : 1; }\n")
        result = self.prove_red()
        self.assertEqual(1, result.returncode, result.stdout + result.stderr)

    def test_no_test_change_is_blocked(self):
        self.write("engine/src/session.cpp", FIXED)
        self.assertEqual(1, self.prove_red().returncode)

    def test_a_later_feature_test_does_not_vouch_for_a_hollow_fix(self):
        self.commit("fix: double", {"engine/src/session.cpp": FIXED, "tests/test.cpp": "// changed\n" + HOLLOW})
        self.commit("feat: more", {"engine/src/session.cpp": FIXED + "int added() { return 1; }\n",
                                   "tests/test.cpp": CHECK + "int added();\nint main() { CHECK(added() == 1); return 0; }\n"})
        result = self.prove_red(title="")
        self.assertEqual(1, result.returncode, result.stdout + result.stderr)

    def test_every_fix_needs_its_own_proof(self):
        self.commit("fix: double", {"engine/src/session.cpp": FIXED, "tests/test.cpp": BITING})
        self.commit("fix: another", {"engine/src/session.cpp": FIXED + "int other() { return 2; }\n",
                                     "tests/test.cpp": "// again\n" + BITING})
        result = self.prove_red(title="")
        self.assertEqual(1, result.returncode, result.stdout + result.stderr)

    def test_fix_without_its_own_test_is_blocked(self):
        self.commit("fix: double", {"engine/src/session.cpp": FIXED})
        self.commit("test: add", {"tests/test.cpp": BITING})
        self.assertEqual(1, self.prove_red(title="").returncode)

    def test_a_run_that_fails_without_a_failing_test_is_not_proof(self):
        self.commit("fix: double", {"engine/src/session.cpp": FIXED, "tests/test.cpp": "// changed\n" + HOLLOW,
                                    "tests/run_tests.sh": "echo 'No space left on device'\nexit 1\n"})
        result = self.prove_red(title="")
        self.assertEqual(1, result.returncode, result.stdout + result.stderr)
        self.assertIn("没跑成", result.stdout.decode("utf-8"))

    def unit_fix(self, script):
        self.commit("chore: wrapper", {"gradlew": "#!/bin/sh\n" + script, "app/src/main/kotlin/A.kt": "val a = 1\n"})
        self.git("branch", "-f", "base")
        self.commit("fix(app): a", {"app/src/main/kotlin/A.kt": "val a = 2\n",
                                    "app/src/test/kotlin/ATest.kt": "class ATest {\n    fun t() = Unit\n}\n"})
        os.environ["ANDROID_HOME"] = self.root
        return self.prove_red(title="")

    def writing(self, cases, code):
        return ("mkdir -p app/build/test-results/testDebugUnitTest\n"
                "echo '<testsuite>%s</testsuite>' > app/build/test-results/testDebugUnitTest/r.xml\nexit %d\n"
                % (cases, code))

    def gradle_script(self, red, green, old='grep -q "val a = 1" app/src/main/kotlin/A.kt'):
        return "if %s; then\n%sfi\n%s" % (old, self.writing(red, 1), self.writing(green, int("<failure" in green)))

    def report(self, classname):
        red = '<testcase classname="%s" name="t"><failure message="x"/></testcase>' % classname
        return self.gradle_script(red, '<testcase classname="%s" name="t"/>' % classname)

    def test_missing_android_sdk_is_not_proof(self):
        result = self.unit_fix("echo 'SDK location not found'\nexit 1\n")
        self.assertEqual(1, result.returncode, result.stdout + result.stderr)
        self.assertIn("没跑成", result.stdout.decode("utf-8"))

    def test_failing_test_case_from_the_fix_is_proof(self):
        result = self.unit_fix(self.report("pkg.ATest"))
        self.assertEqual(0, result.returncode, result.stdout + result.stderr)

    def test_failing_test_case_from_elsewhere_is_not_proof(self):
        self.assertEqual(1, self.unit_fix(self.report("pkg.OtherTest")).returncode)

    def cases_fix(self, before, after, red=(), message="", extra=None, title="", others=()):
        def report(failing):
            cases = [("pkg.ATest", name, name in failing) for name in ("kept", "first", "second", "has a space")]
            cases += [(owner, name, bool(failing)) for owner, name in others]
            return "".join('<testcase classname="%s" name="%s">%s</testcase>'
                           % (owner, name, '<failure message="x"/>' if failed else "") for owner, name, failed in cases)

        script = self.gradle_script(report(red), report(()))
        self.commit("chore: wrapper", {"gradlew": "#!/bin/sh\n" + script, "app/src/main/kotlin/A.kt": "val a = 1\n",
                                       "app/src/test/kotlin/ATest.kt": before})
        self.git("branch", "-f", "base")
        files = {"app/src/main/kotlin/A.kt": "val a = 2\n", "app/src/test/kotlin/ATest.kt": after}
        self.commit("fix(app): a" + ("\n\n" + message if message else ""), dict(files, **(extra or {})))
        os.environ["ANDROID_HOME"] = self.root
        result = self.prove_red(title=title)
        return result.returncode, result.stdout.decode("utf-8")

    def suite(self, **cases):
        return "class ATest {\n%s}\n" % "".join(
            "    @Test\n    fun %s() {\n        check(%s)\n    }\n\n" % (name, body) for name, body in cases.items())

    def test_every_new_case_has_to_be_red(self):
        code, output = self.cases_fix(self.suite(kept="a"), self.suite(kept="a", first="b", second="c"), red=("first",))
        self.assertEqual(1, code, output)
        self.assertIn("ATest.second", output)
        self.assertNotIn("ATest.first", output)
        self.assertNotIn("ATest.kept", output)

    def test_every_changed_case_has_to_be_red(self):
        code, output = self.cases_fix(self.suite(kept="a", second="c"), self.suite(kept="a", first="b", second="d"),
                                      red=("first",))
        self.assertEqual(1, code, output)
        self.assertIn("ATest.second", output)

    def test_green_case_declared_as_unchanged_behavior_passes(self):
        code, output = self.cases_fix(self.suite(), self.suite(first="b", second="c"), red=("first",),
                                      message="Unchanged-behavior: ATest.second: the other direction stays as it was")
        self.assertEqual(0, code, output)

    def test_declaration_without_a_reason_is_not_enough(self):
        code, output = self.cases_fix(self.suite(), self.suite(first="b", second="c"), red=("first",),
                                      message="Unchanged-behavior: ATest.second:")
        self.assertEqual(1, code, output)

    def test_declaring_every_case_does_not_replace_the_proof(self):
        code, output = self.cases_fix(self.suite(), self.suite(second="c"), red=("kept",),
                                      message="Unchanged-behavior: ATest.second: stays")
        self.assertEqual(1, code, output)

    def test_case_that_only_moved_is_not_a_new_case(self):
        before = self.suite(kept="a", second="c")
        code, output = self.cases_fix(before, self.suite(second="c", kept="a", first="b"), red=("first",))
        self.assertEqual(0, code, output)

    def test_backquoted_case_names_are_read(self):
        after = "class ATest {\n    @Test\n    fun `has a space`() = check(\"\"\"\nraw\n\"\"\" == a)\n}\n"
        code, output = self.cases_fix(self.suite(), after, red=("kept",))
        self.assertEqual(1, code, output)
        self.assertIn("ATest.has a space", output)

    def test_case_right_under_an_annotated_class_keeps_its_class_and_extent(self):
        def annotated(**cases):
            return "@RunWith(Runner::class)\n" + self.suite(**cases)

        code, output = self.cases_fix(annotated(kept="a", second="c"), annotated(kept="a", second="d"), red=("kept",))
        self.assertEqual(1, code, output)
        self.assertIn("ATest.second", output)
        self.assertNotIn("ATest.kept", output)

    def test_fully_qualified_annotation_is_still_a_case(self):
        after = self.suite(first="b", second="c").replace("@Test", "@org.junit.Test")
        code, output = self.cases_fix(self.suite(), after, red=("first",))
        self.assertEqual(1, code, output)
        self.assertIn("ATest.second", output)

    def test_class_on_the_same_line_as_its_annotation_keeps_its_cases_apart(self):
        after = "@RunWith(Runner::class) " + self.suite(first="b", second="c")
        code, output = self.cases_fix(self.suite(), after, red=("first",))
        self.assertEqual(1, code, output)
        self.assertIn("ATest.second", output)
        self.assertNotIn("ATest.first", output)

    def test_annotation_that_is_not_read_as_a_case_stops_the_gate(self):
        after = self.suite(first="b").replace("\n}\n", "\n    @Test\n    fun <T> generic() = Unit\n}\n")
        code, output = self.cases_fix(self.suite(), after, red=("first",))
        self.assertEqual(1, code, output)
        self.assertIn("认出 1 条用例，`@Test` 有 2 个", output)

    def test_missing_declarations_are_printed_ready_to_paste(self):
        code, output = self.cases_fix(self.suite(), self.suite(first="b", second="c", kept="d"), red=("first",))
        self.assertEqual(1, code, output)
        self.assertIn("\nUnchanged-behavior: ATest.kept: <理由>\n", output.replace("\r", ""))
        self.assertIn("\nUnchanged-behavior: ATest.second: <理由>\n", output.replace("\r", ""))

    def test_reason_of_punctuation_or_a_few_characters_is_not_accepted(self):
        for reason in (".", "……。", "ok", "<理由>", "- - - -"):
            with self.subTest(reason=reason):
                self.setUp()
                code, output = self.cases_fix(self.suite(), self.suite(first="b", second="c"), red=("first",),
                                              message="Unchanged-behavior: ATest.second: " + reason)
                self.assertEqual(1, code, output)

    def test_same_name_red_in_another_class_does_not_count(self):
        code, output = self.cases_fix(self.suite(), self.suite(first="b", second="c"), red=("first",),
                                      others=(("pkg.BTest", "second"),))
        self.assertEqual(1, code, output)
        self.assertIn("ATest.second", output)

    def test_same_class_name_in_another_package_does_not_count(self):
        after = "package pkg\n" + self.suite(first="b", second="c")
        code, output = self.cases_fix(self.suite(), after, red=("first",), others=(("q.ATest", "second"),))
        self.assertEqual(1, code, output)
        self.assertIn("ATest.second", output)

    def test_inherited_case_counts_only_through_a_subclass(self):
        base = "abstract class Base {\n    @Test\n    fun second() = check(c)\n}\n"
        files = {"app/src/test/kotlin/Base.kt": base}
        code, output = self.cases_fix(self.suite(), self.suite(first="b"), red=("first",), extra=files,
                                      others=(("pkg.Unrelated", "second"),))
        self.assertEqual(1, code, output)
        self.assertIn("Base.second", output)
        self.setUp()
        files["app/src/test/kotlin/Sub.kt"] = "class Sub : Base()\n"
        code, output = self.cases_fix(self.suite(), self.suite(first="b"), red=("first",), extra=files,
                                      others=(("pkg.Sub", "second"),))
        self.assertEqual(0, code, output)

    def test_every_changed_engine_test_program_has_to_be_red(self):
        runner = ("#!/bin/sh\necho '1/2 Test #1: a.one ....***Failed'\necho '2/2 Test #2: a.two ....   Passed'\n"
                  "echo '  1 - a.one (Failed)'\nexit 8\n")
        self.commit("chore: runner", {"tests/run_tests.sh": runner})
        self.git("branch", "-f", "base")
        files = {"engine/src/session.cpp": FIXED, "tests/a/one.cpp": "1\n", "tests/a/two.cpp": "2\n"}
        self.commit("fix: double", files)
        result = self.prove_red(title="")
        self.assertEqual(1, result.returncode, result.stdout + result.stderr)
        self.assertIn("a.two", result.stdout.decode("utf-8"))
        self.git("commit", "-q", "--amend", "-m", "fix: double\n\nUnchanged-behavior: a.two: stays")
        result = self.prove_red(title="")
        self.assertEqual(0, result.returncode, result.stdout + result.stderr)

    def engine_fix(self, changed, ran=("a.one_test",), base=None):
        log = os.path.join(self.root, "targets.txt").replace("\\", "/")
        lines = "".join("echo '1/1 Test #1: %s ....***Failed'\necho '  1 - %s (Failed)'\n" % (n, n) for n in ran)
        runner = "#!/bin/sh\necho \"$*\" >> \"%s\"\n%sexit 8\n" % (log, lines)
        self.commit("chore: runner", dict(base or {}, **{"tests/run_tests.sh": runner}))
        self.git("branch", "-f", "base")
        for path, text in changed.items():
            if text is None:
                os.remove(os.path.join(self.root, path))
            else:
                self.write(path, text)
        self.write("engine/src/session.cpp", FIXED)
        self.git("add", "-A")
        self.git("commit", "-q", "-m", "fix: double")
        result = self.prove_red(title="")
        with open(log, encoding="utf-8") as handle:
            calls = [line.split() for line in handle.read().splitlines()]
        return result.returncode, result.stdout.decode("utf-8"), calls

    def test_changed_engine_cases_are_the_only_targets_built_and_run(self):
        code, output, calls = self.engine_fix({"tests/a/one_test.cpp": "1\n", "tests/b/two_test.cpp": "2\n"},
                                              ran=("a.one_test", "b.two_test"))
        self.assertEqual(0, code, output)
        self.assertEqual([["a.one_test", "b.two_test"]], calls, output)

    def test_anything_else_under_the_engine_tests_runs_the_whole_suite(self):
        for other in ("tests/support.h", "tests/golden/a.txt", "tests/CMakeLists.txt", "tests/a/fixtures/x.txt",
                      "tests/a/helper.cpp", "tests/resources/without_kenlm_test.cpp"):
            with self.subTest(other):
                self.setUp()
                code, output, calls = self.engine_fix({"tests/a/one_test.cpp": "1\n", other: "x\n"})
                self.assertEqual(0, code, output)
                self.assertEqual([[]], calls, output)

    def test_a_removed_engine_fixture_runs_the_whole_suite(self):
        code, output, calls = self.engine_fix({"tests/a/one_test.cpp": "1\n", "tests/a/data.txt": None},
                                              base={"tests/a/data.txt": "d\n"})
        self.assertEqual(0, code, output)
        self.assertEqual([[]], calls, output)

    def test_a_chosen_case_that_did_not_run_is_not_a_pass(self):
        code, output, _ = self.engine_fix({"tests/a/one_test.cpp": "1\n", "tests/b/two_test.cpp": "2\n"},
                                          ran=("a.one_test",))
        self.assertEqual(1, code, output)
        self.assertIn("b.two_test", output)
        self.assertIn("没有出现", output)

    @unittest.skipUnless(shutil.which("cmake"), "需要 cmake")
    def test_the_engine_runner_takes_the_targets_it_is_given(self):
        shutil.copy(os.path.join(ROOT, "tests", "run_tests.sh"), os.path.join(self.root, "tests", "run_tests.sh"))
        self.write("tests/CMakeLists.txt",
                   "cmake_minimum_required(VERSION 3.18)\nproject(t LANGUAGES CXX)\nenable_testing()\n"
                   "foreach(name a.one_test a.two_test)\n    add_executable(${name} ${name}.cpp)\n"
                   "    add_test(NAME ${name} COMMAND ${name})\nendforeach()\n")
        self.write("tests/a.one_test.cpp", "int main() { return 0; }\n")
        self.write("tests/a.two_test.cpp", "int main() { return 1; }\n")

        def run(*targets):
            return subprocess.run([SHELL, "tests/run_tests.sh", *targets], cwd=self.root, capture_output=True)

        chosen = run("a.one_test")
        self.assertEqual(0, chosen.returncode, chosen.stdout + chosen.stderr)
        self.assertIn(b"a.one_test", chosen.stdout)
        self.assertNotIn(b"a.two_test", chosen.stdout)
        self.assertNotEqual(0, run("a.none_test").returncode)
        self.assertNotEqual(0, run().returncode)

    def test_fix_title_without_product_changes_asks_for_test(self):
        self.commit("fix(e2e): wait", {"tools/e2e.py": "x = 1\n", "tests/test.cpp": "// changed\n" + HOLLOW})
        result = self.prove_red(title="fix(e2e): wait")
        self.assertEqual(1, result.returncode, result.stdout + result.stderr)
        self.assertIn("没有产品代码改动，标题请用 `test`", result.stdout.decode("utf-8"))

    def coverage(self):
        return subprocess.run([sys.executable, "-B", os.path.join(TOOLS, "changed_coverage.py"), "--base", "base",
                               "--root", self.root], capture_output=True)

    def test_unexecuted_new_code_fails_and_is_listed(self):
        self.write("engine/src/session.cpp", PRODUCT + "int unused(int v) {\n    int a = v;\n    return a + 1;\n}\n")
        result = self.coverage()
        self.assertEqual(1, result.returncode, result.stdout + result.stderr)
        self.assertIn("engine/src/session.cpp", result.stdout.decode("utf-8"))

    def test_executed_change_passes(self):
        self.write("engine/src/session.cpp", FIXED)
        result = self.coverage()
        self.assertEqual(0, result.returncode, result.stdout + result.stderr)

    def test_new_source_that_tests_never_build_fails(self):
        self.write("engine/src/providers/x.cpp", "int x(int v) {\n    return v;\n}\n")
        self.assertEqual(1, self.coverage().returncode)

    def logged_fix(self, after, red, extra=None, broken=False, alone=False):
        log = os.path.join(self.root, "gradle-calls.txt").replace("\\", "/")

        def report(failing):
            return "".join('<testcase classname="%s" name="%s">%s</testcase>'
                           % (owner, name, '<failure message="x"/>' if failing else "") for owner, name in red)

        run = "echo 'Compilation error'\nexit 1\n" if broken else self.gradle_script(
            report(True), report(False), *(["true"] if alone else []))
        script = 'echo "$*" >> "%s"\n' % log + run
        self.commit("chore: wrapper", {"gradlew": "#!/bin/sh\n" + script, "app/src/main/kotlin/A.kt": "val a = 1\n"})
        self.git("branch", "-f", "base")
        files = {"app/src/main/kotlin/A.kt": "val a = 2\n", "app/src/test/kotlin/ATest.kt": after}
        self.commit("fix(app): a", dict(files, **(extra or {})))
        os.environ["ANDROID_HOME"] = self.root
        result = self.prove_red(title="")
        with open(log, encoding="utf-8") as handle:
            calls = [line.split() for line in handle.read().splitlines()]
        filters = [[call[i + 1] for i, word in enumerate(call) if word == "--tests"] for call in calls]
        return result.returncode, result.stdout.decode("utf-8"), filters

    def test_engine_tests_changed_alongside_do_not_widen_the_unit_proof(self):
        cpp = {"tests/a/one.cpp": "class Probe {};\n"}
        code, output, filters = self.logged_fix(self.suite(first="b"), [("pkg.ATest", "first")], extra=cpp)
        self.assertEqual(0, code, output)
        self.assertEqual([["*ATest"]] * 2, filters, output)

    def test_a_unit_resource_changed_with_engine_tests_still_runs_everything(self):
        files = {"tests/a/one.cpp": "1\n", "app/src/test/resources/golden/a.txt": "a\n"}
        code, output, filters = self.logged_fix(self.suite(first="b"), [("pkg.ATest", "first")], extra=files)
        self.assertEqual([[]], filters, output)

    def test_unit_proof_runs_only_the_changed_classes_and_their_heirs(self):
        heirs = {"app/src/test/kotlin/Sub.kt": "open class Sub : ATest()\nclass Unrelated\n",
                 "app/src/test/kotlin/Leaf.kt": "class Leaf : Sub()\n"}
        self.commit("test: heirs", heirs)
        code, output, filters = self.logged_fix("open " + self.suite(first="b"), [("pkg.ATest", "first")])
        self.assertEqual(0, code, output)
        self.assertEqual([["*ATest", "*Leaf", "*Sub"]] * 2, filters, output)

    def test_change_without_a_test_class_runs_everything_and_says_so(self):
        code, output, filters = self.logged_fix("class ATest\n", [("pkg.ATest", "first")])
        self.assertEqual([[]], filters, output)
        self.assertIn("整套", output)

    def test_changed_test_resource_runs_everything(self):
        resource = {"app/src/test/resources/golden/a.txt": "a\n"}
        code, output, filters = self.logged_fix(self.suite(first="b"), [("pkg.ATest", "first")], extra=resource)
        self.assertEqual(0, code, output)
        self.assertEqual([[]], filters, output)

    def test_filtered_run_that_proves_nothing_is_judged_on_the_whole_suite(self):
        code, output, filters = self.logged_fix(self.suite(first="b"), [("pkg.OtherTest", "other")])
        self.assertEqual(1, code, output)
        self.assertEqual([["*ATest"], []], filters, output)
        self.assertIn("不在本次提交改的测试文件里", output)

    def test_case_that_also_fails_alone_on_the_fixed_code_is_not_proof(self):
        code, output, filters = self.logged_fix(self.suite(first="b"), [("pkg.ATest", "first")], alone=True)
        self.assertEqual(1, code, output)
        self.assertIn("单独跑本来就不过", output)
        self.assertEqual([["*ATest"]] * 2, filters, output)

    def test_every_class_of_a_changed_file_is_run(self):
        after = self.suite(first="b") + "class Second\n"
        _, output, filters = self.logged_fix(after, [("pkg.ATest", "first")])
        self.assertEqual(["*ATest", "*Second"], filters[0], output)

    def switched_fix(self, title, subject):
        red = '<testcase classname="pkg.ATest" name="first"><failure message="x"/></testcase>'
        fixed = ('[ ! -f app/src/main/kotlin/Gone.kt ] && [ ! -f app/src/main/kotlin/Old.kt ] '
                 '&& grep -q moved app/src/main/kotlin/New.kt && grep -q added app/src/main/kotlin/Added.kt')
        script = self.gradle_script(red, '<testcase classname="pkg.ATest" name="first"/>', "! { %s; }" % fixed)
        self.commit("chore: wrapper", {"gradlew": "#!/bin/sh\n" + script, "app/src/main/kotlin/Gone.kt": "val g = 1\n",
                                       "app/src/main/kotlin/Old.kt": "val moved = 1\n"})
        self.git("branch", "-f", "base")
        self.git("rm", "-q", "app/src/main/kotlin/Gone.kt")
        self.git("mv", "app/src/main/kotlin/Old.kt", "app/src/main/kotlin/New.kt")
        self.commit(subject, {"app/src/main/kotlin/Added.kt": "val added = 1\n",
                              "app/src/test/kotlin/ATest.kt": self.suite(first="b")})
        os.environ["ANDROID_HOME"] = self.root
        return self.prove_red(title=title)

    def test_the_fixed_tree_drops_deleted_and_renamed_files(self):
        result = self.switched_fix("", "fix(app): a")
        self.assertEqual(0, result.returncode, result.stdout.decode("utf-8"))

    def test_the_whole_pull_request_is_confirmed_on_its_own_tree(self):
        result = self.switched_fix("fix(app): a", "feat: a")
        self.assertEqual(0, result.returncode, result.stdout.decode("utf-8"))

    def case(self, owner, name, child=""):
        return '<testcase classname="%s" name="%s">%s</testcase>' % (owner, name, child)

    def rerun(self, red, green="", after_fix=None, heirs=""):
        script = self.gradle_script(red, green)
        if after_fix:
            script = 'if grep -q "val a = 1" app/src/main/kotlin/A.kt; then\n%sfi\n%s' % (self.writing(red, 1), after_fix)
        base = {"gradlew": "#!/bin/sh\n" + script, "app/src/main/kotlin/A.kt": "val a = 1\n"}
        if heirs:
            base["app/src/test/kotlin/Sub.kt"] = heirs
        self.commit("chore: wrapper", base)
        self.git("branch", "-f", "base")
        self.commit("fix(app): a", {"app/src/main/kotlin/A.kt": "val a = 2\n",
                                    "app/src/test/kotlin/ATest.kt": "open " + self.suite(first="b")})
        os.environ["ANDROID_HOME"] = self.root
        result = self.prove_red(title="")
        return result.returncode, result.stdout.decode("utf-8")

    def assertNotPassedAlone(self, code, output, label):
        self.assertEqual(1, code, output)
        self.assertIn("单独跑本来就不过", output)
        self.assertIn(label, output)

    def test_red_case_that_does_not_pass_on_the_fixed_code_is_not_proof(self):
        red = self.case("pkg.ATest", "first", FAILED)
        for green in (self.case("pkg.ATest", "first", "<skipped/>"),
                      self.case("pkg.ATest", "first", '<error message="x"/>'),
                      self.case("pkg.ATest", "other"),
                      self.case("pkg.ATest", "first[0]")):
            with self.subTest(green=green):
                self.setUp()
                self.assertNotPassedAlone(*self.rerun(red, green), "ATest.first")

    def test_every_red_parameter_of_a_case_has_to_pass(self):
        red = self.case("pkg.ATest", "first[0]", FAILED) + self.case("pkg.ATest", "first[1]", FAILED)
        green = self.case("pkg.ATest", "first[0]") + self.case("pkg.ATest", "first[1]", "<skipped/>")
        self.assertNotPassedAlone(*self.rerun(red, green), "ATest.first[1]")

    def test_red_inherited_case_has_to_pass_in_its_subclass(self):
        own = self.case("pkg.ATest", "first", FAILED)
        passed = self.case("pkg.ATest", "first")
        red = own + self.case("pkg.Sub", "inherited", FAILED)
        for heir in ("", self.case("pkg.Sub", "inherited", "<skipped/>"),
                     self.case("pkg.Sub", "initializationError", FAILED),
                     self.case("pkg.Sub", "inherited", FAILED)):
            with self.subTest(heir=heir):
                self.setUp()
                self.assertNotPassedAlone(*self.rerun(red, passed + heir, heirs="class Sub : ATest()\n"),
                                          "Sub.inherited")
        self.setUp()
        code, output = self.rerun(red, passed + self.case("pkg.Sub", "inherited"), heirs="class Sub : ATest()\n")
        self.assertEqual(0, code, output)

    def test_case_that_only_fails_after_the_fix_is_not_proof(self):
        red = self.case("pkg.ATest", "first", FAILED) + self.case("pkg.ATest", "kept")
        green = self.case("pkg.ATest", "first") + self.case("pkg.ATest", "kept", FAILED)
        self.assertNotPassedAlone(*self.rerun(red, green), "ATest.kept")

    def test_report_left_by_the_first_run_does_not_count(self):
        second = self.writing(self.case("pkg.ATest", "first"), 0).replace("r.xml", "g.xml")
        code, output = self.rerun(self.case("pkg.ATest", "first", FAILED), after_fix=second)
        self.assertEqual(0, code, output)

    def test_fixed_code_that_does_not_compile_is_said_to_be_the_fixed_code(self):
        code, output = self.rerun(self.case("pkg.ATest", "first", FAILED),
                                  after_fix="echo 'Compilation error'\nexit 1\n")
        self.assertEqual(1, code, output)
        self.assertIn("修复后的代码上编译不过", output)
        self.assertNotIn("修复前的代码上编译不过", output)

    def test_each_fix_commit_is_confirmed_on_its_own_version(self):
        def version(number, second):
            return 'grep -q "val a = %d" app/src/main/kotlin/A.kt && %sgrep -q second app/src/test/kotlin/ATest.kt' % (
                number, "" if second else "! ")

        names = ("first", "second")
        red = "".join(self.case("pkg.ATest", name, FAILED) for name in names)
        green = "".join(self.case("pkg.ATest", name) for name in names)
        fixed = "{ %s; } || { %s; }" % (version(2, False), version(3, True))
        script = self.gradle_script(red, green, "! { %s; }" % fixed)
        self.commit("chore: wrapper", {"gradlew": "#!/bin/sh\n" + script, "app/src/main/kotlin/A.kt": "val a = 1\n"})
        self.git("branch", "-f", "base")
        for number, cases in ((2, {"first": "b"}), (3, {"first": "b", "second": "c"})):
            self.commit("fix(app): %d" % number, {"app/src/main/kotlin/A.kt": "val a = %d\n" % number,
                                                  "app/src/test/kotlin/ATest.kt": self.suite(**cases)})
        os.environ["ANDROID_HOME"] = self.root
        result = self.prove_red(title="")
        self.assertEqual(0, result.returncode, result.stdout.decode("utf-8"))

    def test_the_whole_pull_request_is_confirmed_with_uncommitted_files(self):
        script = self.gradle_script(self.case("pkg.ATest", "first", FAILED), self.case("pkg.ATest", "first"),
                                    '! grep -q "val a = 3" app/src/main/kotlin/A.kt')
        self.commit("chore: wrapper", {"gradlew": "#!/bin/sh\n" + script, "app/src/main/kotlin/A.kt": "val a = 1\n"})
        self.git("branch", "-f", "base")
        self.commit("feat: a", {"app/src/main/kotlin/A.kt": "val a = 2\n",
                                "app/src/test/kotlin/ATest.kt": self.suite(first="b")})
        self.write("app/src/main/kotlin/A.kt", "val a = 3\n")
        os.environ["ANDROID_HOME"] = self.root
        result = self.prove_red(title="fix(app): a")
        self.assertEqual(0, result.returncode, result.stdout.decode("utf-8"))

    def test_compile_failure_is_not_run_twice(self):
        code, output, filters = self.logged_fix(self.suite(first="b"), [], broken=True)
        self.assertEqual(1, code, output)
        self.assertEqual([["*ATest"]], filters, output)


class BridgeOrderTest(RepoTest):
    def test_passing_an_ordinal_to_the_engine_is_blocked(self):
        self.kotlin("engine/Forms.kt", "object N { external fun f(form: Int) }\nfun g(x: Kind) = N.f(x.ordinal)")
        self.assertBlocked("api", "声明顺序")

    def test_reading_an_enum_by_position_is_blocked(self):
        self.kotlin("engine/Forms.kt", "fun g(code: Int) = Kind.entries[code]")
        self.assertBlocked("api", "声明顺序")

    def test_ordinals_away_from_the_bridge_are_allowed(self):
        self.kotlin("ime/Menu.kt", "fun g(x: Kind) = x.ordinal")
        self.assertClean()


class SchemeNameTest(RepoTest):
    JUDGMENT = "bool f(InputScheme s) { return s == InputScheme::Wubi; }\n"

    def test_naming_a_scheme_outside_its_owners_is_blocked(self):
        self.write("engine/src/pipeline/english.cpp", self.JUDGMENT)
        self.assertBlocked("api", "traits_of")

    def test_schemes_and_the_capability_table_may_name_schemes(self):
        self.write("engine/src/schemes/registry.cpp", self.JUDGMENT)
        self.write("engine/include/msime/types/scheme_traits.h", self.JUDGMENT)
        self.assertClean()

    def test_a_name_inside_a_comment_is_ignored(self):
        self.write("engine/src/pipeline/english.cpp", "// InputScheme::Wubi\n")
        self.assertClean()


class SchemeBranchTest(RepoTest):
    def blocked(self, code):
        self.kotlin("ime/Chooser.kt", code)
        self.assertBlocked("api", "按名字判断输入方案")

    def test_comparing_with_a_named_scheme_is_blocked(self):
        self.blocked("fun f(s: EngineScheme) = s == EngineScheme.WUBI")

    def test_comparing_from_the_left_is_blocked(self):
        self.blocked("fun f(s: ChineseScheme?) = ChineseScheme.ZHUYIN != s")

    def test_a_when_branch_on_a_scheme_is_blocked(self):
        self.blocked("fun f(s: EngineScheme) = when (s) {\n    EngineScheme.QUANPIN, EngineScheme.WUBI -> 1\n    else -> 0\n}")

    def test_a_set_of_schemes_is_blocked(self):
        self.blocked("val letters = setOf(EngineScheme.QUANPIN, EngineScheme.WUBI)")

    def test_importing_a_scheme_by_name_is_blocked(self):
        self.blocked("import app.msime.android.engine.EngineScheme.WUBI\n")

    def test_choosing_a_scheme_is_allowed(self):
        self.kotlin("ime/Chooser.kt", "fun f(s: EngineScheme?, e: Engine) {\n    e.use(s ?: EngineScheme.QUANPIN)\n"
                    "    e.use(EngineScheme.NINE_KEY)\n}")
        self.assertClean()

    def test_the_generated_conversion_may_branch(self):
        self.kotlin("ime/SchemeNumbers.kt", "fun f(s: ChineseScheme) = when (s) {\n"
                    "    ChineseScheme.QUANPIN -> EngineScheme.QUANPIN\n}")
        self.assertClean()


if __name__ == "__main__":
    unittest.main()
