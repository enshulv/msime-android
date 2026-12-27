import glob
import os
import subprocess
import sys
import unittest

from realrepo import RealRepoTest
from support import JAVA, ROOT, TOOLS

USES = "uses: ./.github/actions/comparison-base"


class ComparisonBaseTest(RealRepoTest):
    def commit(self, relative, text):
        self.write(relative, text)
        self.git("add", "-A")
        self.git("commit", "-q", "-m", "chore: " + relative)

    def head(self, revision="HEAD"):
        return self.git("rev-parse", revision).decode().strip()

    def merged_after_the_target_moved(self, on_target, on_branch):
        stale = self.head()
        self.git("checkout", "-q", "-B", "topic")
        for relative in on_branch:
            self.commit(relative, "package app.msime.android.core\n")
        topic = self.head()
        self.git("checkout", "-q", "main")
        for relative in on_target:
            self.commit(relative, "\n")
        moved = self.head()
        self.git("merge", "-q", "--no-ff", "-m", "merge", "topic")
        return stale, topic, moved

    def pick(self, **event):
        env = {name: value for name, value in os.environ.items() if name not in ("PR_BASE", "PR_HEAD", "BEFORE")}
        done = subprocess.run([sys.executable, "-B", os.path.join(TOOLS, "comparison_base.py")], cwd=self.root, check=True,
                              capture_output=True, env=dict(env, **event))
        name, _, value = done.stdout.decode().strip().partition("=")
        self.assertEqual("BASE", name)
        return value

    def mixed(self, base):
        return [str(f) for f in self.report(base).findings if "[gate-scope]" in str(f)]

    def test_a_gate_change_merged_meanwhile_is_not_charged_to_the_pull_request(self):
        stale, topic, moved = self.merged_after_the_target_moved(["tools/elsewhere.py"], [JAVA + "core/Shown.kt"])
        self.assertTrue(self.mixed(stale))
        picked = self.pick(PR_BASE=stale, PR_HEAD=topic)
        self.assertEqual(moved, picked)
        self.assertEqual([], self.mixed(picked))

    def test_a_pull_request_that_mixes_gate_and_product_changes_is_still_reported(self):
        stale, topic, _ = self.merged_after_the_target_moved(
            ["docs/elsewhere.txt"], ["tools/own.py", JAVA + "core/Shown.kt"])
        self.assertTrue(self.mixed(self.pick(PR_BASE=stale, PR_HEAD=topic)))

    def test_the_base_to_upgrade_from_does_not_hold_the_pull_request(self):
        stale, topic, _ = self.merged_after_the_target_moved([], [JAVA + "core/Shown.kt"])
        picked = self.pick(PR_BASE=stale, PR_HEAD=topic)
        self.assertNotIn("core/Shown.kt", self.git("ls-tree", "-r", "--name-only", picked).decode())

    def test_a_branch_that_merged_the_target_itself_is_not_taken_for_the_merge_commit(self):
        stale, _, _ = self.merged_after_the_target_moved(["docs/elsewhere.txt"], [JAVA + "core/Shown.kt"])
        self.assertEqual(stale, self.pick(PR_BASE=stale, PR_HEAD=self.head()))

    def test_a_checkout_that_is_not_a_merge_commit_keeps_the_base_of_the_event(self):
        stale = self.head()
        self.commit(JAVA + "core/Shown.kt", "package app.msime.android.core\n")
        self.assertEqual(stale, self.pick(PR_BASE=stale, PR_HEAD=self.head()))

    def test_a_push_compares_with_the_commit_before_it_or_with_main(self):
        before = self.head()
        self.commit("docs/pushed.txt", "\n")
        self.assertEqual(before, self.pick(BEFORE=before))
        self.assertEqual("origin/main", self.pick(BEFORE="0" * 40))
        self.assertEqual("origin/main", self.pick())


class ComparisonBaseUseTest(unittest.TestCase):
    def read(self, *parts):
        with open(os.path.join(ROOT, ".github", *parts), encoding="utf-8") as handle:
            return handle.read()

    def test_no_workflow_takes_the_base_from_the_event_by_itself(self):
        for path in glob.glob(os.path.join(ROOT, ".github", "workflows", "*.y*ml")):
            with open(path, encoding="utf-8") as handle:
                self.assertNotIn("pull_request.base.sha", handle.read(), os.path.basename(path))

    def test_every_job_that_compares_asks_the_same_action(self):
        self.assertEqual(3, self.read("workflows", "ci.yml").count(USES))
        self.assertEqual(1, self.read("workflows", "e2e-smoke.yml").count(USES))
        self.assertIn("tools/comparison_base.py", self.read("actions", "comparison-base", "action.yml"))


if __name__ == "__main__":
    unittest.main()
