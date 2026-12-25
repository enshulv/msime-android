import json
import os
import posixpath
import re
import subprocess
import sys
import tempfile
import unittest

TOOLS = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ROOT = os.path.dirname(TOOLS)
sys.path.insert(0, TOOLS)

import ci_scope  # noqa: E402

FULL = {"engine": "run", "android": "run"}
APP_ONLY = {"engine": "skip", "android": "run"}
DOCS_ONLY = {"engine": "skip", "android": "skip"}


def needs(engine="success", sanitize="success", android="success", checks="success", scope="success", plan=None,
          unit="success"):
    results = {"scope": scope, "engine": engine, "sanitize": sanitize, "android": android, "checks": checks,
               "unit": unit}
    found = {name: {"result": result, "outputs": {}} for name, result in results.items()}
    found["scope"]["outputs"] = FULL if plan is None else plan
    return found


ENGINE_TEST_DICTIONARY_DIRECTORY = "app/src/main/assets/dict"


def app_paths_named_in(text):
    named = set(re.findall(r"app/src(?:/[\w.-]*\w)*", text))
    for relative in re.findall(r"/(?:\.\./)+[\w./-]*\w", text):
        named.add(posixpath.normpath(ENGINE_TEST_DICTIONARY_DIRECTORY + relative))
    for joined in re.findall(r"""["']app["'](?:\s*/\s*["'][\w.-]+["'])+""", text):
        named.add("/".join(re.findall(r"""["']([\w.-]+)["']""", joined)))
    return {path for path in named if path.startswith("app/")}


def runs_the_engine_tests(named):
    inside_application = any(root.startswith(named + "/") for root in ci_scope.APPLICATION_ROOTS)
    return not inside_application and all(
        ci_scope.plan([path])["engine"] == "run" for path in (named, named + "/any"))


class PlanTest(unittest.TestCase):
    def assert_plan(self, expected, *paths):
        for path in paths:
            with self.subTest(path):
                self.assertEqual(expected, ci_scope.plan([path]))

    def test_documents(self):
        self.assert_plan(DOCS_ONLY, "docs/spec.md", "docs/features/a.md", "README.md", "AGENTS.md", "app/AGENTS.md",
                         "engine/AGENTS.md")

    def test_application_code(self):
        self.assert_plan(APP_ONLY, "app/src/main/java/app/msime/android/core/A.kt", "app/src/main/kotlin/A.kt",
                         "app/src/main/res/values/strings.xml", "app/src/main/AndroidManifest.xml",
                         "app/src/debug/kotlin/A.kt", "app/src/test/kotlin/app/msime/android/service/ATest.kt")

    def test_engine_side(self):
        self.assert_plan(FULL, "engine/src/session.cpp", "tests/support.h", "contracts/settings/a.toml",
                         "app/src/main/cpp/jni_bridge.cpp", "app/src/main/assets/dict/pinyin.dict",
                         "app/src/main/assets/helpcode/NOTICE.md", "app/src/main/res/font/a.ttf",
                         "app/src/main/res/raw/a.bin", "NOTICE.md", "licenses/OFL-1.1.txt")

    def test_build_fixtures_tools_and_workflows(self):
        self.assert_plan(FULL, "app/build.gradle.kts", "build.gradle.kts", "gradle.properties", "gradlew",
                         "tools/host_engine.py", ".github/workflows/ci.yml",
                         "app/src/test/resources/golden/option-values.txt",
                         "app/src/test/kotlin/app/msime/android/testing/ServiceHarness.kt")

    def test_the_settings_files_the_engine_tests_read(self):
        self.assert_plan(FULL, "app/src/main/java/app/msime/android/settings/SettingKeys.kt",
                         "app/src/main/java/app/msime/android/settings/SettingCatalog.kt")

    def test_unknown_paths(self):
        self.assert_plan(FULL, "newthing/a.kt", "app/proguard.pro", "app/lint.xml", "docs/tool.py",
                         "app/src/main/java/../cpp/a.h")

    def test_the_widest_path_wins(self):
        self.assertEqual(APP_ONLY, ci_scope.plan(["docs/spec.md", "app/src/main/kotlin/A.kt"]))
        self.assertEqual(FULL, ci_scope.plan(["app/src/main/kotlin/A.kt", "engine/src/a.cpp"]))

    def test_no_changes_known_runs_everything(self):
        self.assertEqual(FULL, ci_scope.plan([]))

    def test_every_app_file_named_by_the_engine_tests_runs_them(self):
        named = set()
        for folder, folders, files in os.walk(os.path.join(ROOT, "tests")):
            if os.path.basename(folder) == "tests":
                folders[:] = [name for name in folders if name != "e2e"]
            for name in files:
                with open(os.path.join(folder, name), encoding="utf-8", errors="replace") as handle:
                    named.update(app_paths_named_in(handle.read()))
        self.assertTrue(named)
        for path in sorted(named):
            with self.subTest(path):
                self.assertTrue(runs_the_engine_tests(path))

    def test_application_paths_are_recognised_however_they_are_written(self):
        for text in ('"../../app/src/main/java"', '"../../app/src/main"', '"../../app/src/main/java/A.kt"',
                     'dict + "/../../res/values/strings.xml"', 'ROOT / "app" / "src" / "main" / "java"'):
            with self.subTest(text):
                named = app_paths_named_in(text)
                self.assertTrue(named)
                self.assertFalse(all(map(runs_the_engine_tests, named)))


class RepositoryTest(unittest.TestCase):
    def git(self, *arguments):
        return subprocess.run(["git", "-C", self.root, "-c", "user.name=t", "-c", "user.email=t@t", *arguments],
                              check=True, capture_output=True, text=True).stdout.strip()

    def write(self, path, text):
        full = os.path.join(self.root, path)
        os.makedirs(os.path.dirname(full), exist_ok=True)
        with open(full, "w", encoding="utf-8") as handle:
            handle.write(text)

    def commit(self, path, text="x\n"):
        self.write(path, text)
        self.git("add", ".")
        self.git("commit", "-qm", path)
        return self.git("rev-parse", "HEAD")

    def setUp(self):
        holder = tempfile.TemporaryDirectory()
        self.addCleanup(holder.cleanup)
        self.root = holder.name
        self.git("init", "-q")
        self.write("engine/src/a.cpp", "int a;\n" * 20)
        self.base = self.commit("tools/ci_scope.py")

    def decide(self, event="pull_request", base=None, target="main"):
        return ci_scope.decide(self.root, event, self.base if base is None else base, target)


class ChangedPathsTest(RepositoryTest):
    def test_a_file_moved_out_of_the_engine_still_counts_as_an_engine_change(self):
        os.makedirs(os.path.join(self.root, "docs"))
        self.git("mv", "engine/src/a.cpp", "docs/a.md")
        self.git("commit", "-qm", "move")
        self.assertEqual(FULL, self.decide())

    def test_only_pull_requests_are_narrowed(self):
        self.commit("docs/a.md")
        self.assertEqual(DOCS_ONLY, self.decide())
        self.assertEqual(FULL, self.decide(event="push"))

    def test_only_pull_requests_into_a_fully_checked_branch_are_narrowed(self):
        self.commit("docs/a.md")
        self.assertEqual(DOCS_ONLY, self.decide(target="develop"))
        for target in ("feat/engine", ""):
            with self.subTest(target):
                self.assertEqual(FULL, self.decide(target=target))

    def test_an_unreadable_base_runs_everything(self):
        self.assertEqual(FULL, self.decide(base="0" * 40))
        self.assertEqual(FULL, self.decide(base=""))

    def test_a_base_without_the_rules_runs_everything(self):
        self.git("rm", "-q", "tools/ci_scope.py")
        self.git("commit", "-qm", "before the rules")
        base = self.git("rev-parse", "HEAD")
        self.commit("docs/a.md")
        self.assertEqual(FULL, self.decide(base=base))


class GateCommandTest(RepositoryTest):
    def gate(self, found):
        environment = dict(os.environ, EVENT="pull_request", BASE=self.base, TARGET="main", NEEDS=json.dumps(found),
                           PYTHONIOENCODING="utf-8")
        return subprocess.run([sys.executable, "-B", os.path.join(TOOLS, "ci_scope.py"), "gate"], cwd=self.root,
                              env=environment, capture_output=True).returncode

    def test_the_rule_applied_to_the_same_change_passes(self):
        self.commit("app/src/main/kotlin/A.kt")
        self.assertEqual(0, self.gate(needs(engine="skipped", sanitize="skipped", plan=APP_ONLY)))

    def test_an_android_output_wired_to_the_engine_value_is_red(self):
        self.commit("app/src/main/kotlin/A.kt")
        crossed = {"engine": "skip", "android": "skip"}
        self.assertEqual(1, self.gate(needs(engine="skipped", sanitize="skipped", android="skipped", plan=crossed)))

    def test_a_skip_the_change_does_not_allow_is_red(self):
        self.commit("engine/src/b.cpp")
        self.assertEqual(1, self.gate(needs(engine="skipped", sanitize="skipped", plan=APP_ONLY)))


def problems(found, expected=None):
    return ci_scope.problems(found, FULL if expected is None else expected)


class GateTest(unittest.TestCase):
    def test_everything_ran_and_passed(self):
        self.assertEqual([], problems(needs()))

    def test_skipped_by_rule_is_accepted(self):
        self.assertEqual([], problems(needs(engine="skipped", sanitize="skipped", plan=APP_ONLY), APP_ONLY))
        self.assertEqual([], problems(
            needs(engine="skipped", sanitize="skipped", android="skipped", unit="skipped", plan=DOCS_ONLY), DOCS_ONLY))

    def test_not_run_although_required_is_red(self):
        for job in ("engine", "sanitize", "android", "unit", "checks"):
            for result in ("skipped", "cancelled", "failure"):
                with self.subTest(job=job, result=result):
                    self.assertTrue(problems(needs(**{job: result})))

    def test_a_job_the_rule_left_out_must_not_fail(self):
        self.assertTrue(problems(needs(engine="failure", plan=APP_ONLY), APP_ONLY))
        self.assertTrue(problems(needs(engine="cancelled", plan=APP_ONLY), APP_ONLY))

    def test_without_a_plan_nothing_may_be_skipped(self):
        self.assertTrue(problems(needs(scope="failure", plan={})))
        self.assertTrue(problems(needs(engine="skipped", plan={})))
        self.assertTrue(problems({}))

    def test_a_change_to_application_code_may_not_skip_the_application_jobs(self):
        for job in ("android", "unit"):
            with self.subTest(job):
                found = needs(engine="skipped", sanitize="skipped", plan=APP_ONLY, **{job: "skipped"})
                self.assertTrue(problems(found, APP_ONLY))

    def test_a_job_the_rules_do_not_name_must_succeed(self):
        self.assertEqual([], problems({**needs(), "new": {"result": "success"}}))
        for result in ("skipped", "failure", "cancelled"):
            with self.subTest(result):
                self.assertTrue(problems({**needs(), "new": {"result": result}}))

    def test_the_workflow_hands_each_output_the_value_of_the_same_name(self):
        with open(os.path.join(ROOT, ".github", "workflows", "ci.yml"), encoding="utf-8") as handle:
            wired = re.findall(r"^      (\w+): \$\{\{ steps\.plan\.outputs\.(\w+) \}\}$", handle.read(), re.M)
        self.assertEqual(sorted((name, name) for name in FULL), sorted(wired))

    def test_the_workflow_gate_waits_for_every_job(self):
        with open(os.path.join(ROOT, ".github", "workflows", "ci.yml"), encoding="utf-8") as handle:
            text = handle.read().split("\njobs:\n", 1)[1]
        jobs = re.findall(r"^  ([\w-]+):$", text, re.M)
        waited = re.search(r"^  gate:\n.*?needs: \[([^\]]*)\]", text, re.M | re.S).group(1)
        self.assertEqual(sorted(set(jobs) - {"gate"}), sorted(name.strip() for name in waited.split(",")))


if __name__ == "__main__":
    unittest.main()
