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

    def report(self, classname):
        return ("mkdir -p app/build/test-results/testDebugUnitTest\n"
                "echo '<testsuite><testcase classname=\"%s\" name=\"t\"><failure message=\"x\"/></testcase></testsuite>' "
                "> app/build/test-results/testDebugUnitTest/r.xml\nexit 1\n" % classname)

    def test_missing_android_sdk_is_not_proof(self):
        result = self.unit_fix("echo 'SDK location not found'\nexit 1\n")
        self.assertEqual(1, result.returncode, result.stdout + result.stderr)
        self.assertIn("没跑成", result.stdout.decode("utf-8"))

    def test_failing_test_case_from_the_fix_is_proof(self):
        result = self.unit_fix(self.report("pkg.ATest"))
        self.assertEqual(0, result.returncode, result.stdout + result.stderr)

    def test_failing_test_case_from_elsewhere_is_not_proof(self):
        self.assertEqual(1, self.unit_fix(self.report("pkg.OtherTest")).returncode)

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
