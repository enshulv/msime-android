import json
import unittest

from support import RepoTest


class BaselineTest(RepoTest):
    def setUp(self):
        super().setUp()
        self.write(".github/context.toml", "[references]\n")
        self.write("docs/a.md", "`plannedName`\n")

    def register(self, target):
        entry = {"kind": "fact", "file": "docs/a.md", "target": target, "reason": "planned"}
        self.write(".github/context-baseline.json", json.dumps({"violations": [entry]}))

    def test_a_registered_name_is_reported_as_debt_only(self):
        self.register("plannedName")
        self.assertEqual([], self.findings("docs-fact"))

    def test_a_new_wrong_name_still_fails(self):
        self.register("plannedName")
        self.write("docs/a.md", "`plannedName` `typoName`\n")
        self.assertBlocked("docs-fact", "typoName")


if __name__ == "__main__":
    unittest.main()
