import hashlib
import os
import sys
import tempfile
import unittest

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))

import build
import verify_bundled

PATH = build.BUNDLED_PREFIX + "a.msd"


class VerifyBundledTest(unittest.TestCase):
    def setUp(self):
        self.directory = tempfile.TemporaryDirectory()
        self.addCleanup(self.directory.cleanup)
        self.root = os.path.join(self.directory.name, "root")
        self.out = os.path.join(self.directory.name, "out")
        os.makedirs(os.path.join(self.root, "contracts"))
        os.makedirs(os.path.join(self.root, *build.BUNDLED_PREFIX.split("/")))
        os.makedirs(self.out)
        self.commit(b"built")
        self.register(os.path.join(self.out, build.REGISTRY), b"built")
        self.register(os.path.join(self.root, "contracts", "assets.toml"), b"built")

    def commit(self, content):
        with open(os.path.join(self.root, *PATH.split("/")), "wb") as target:
            target.write(content)

    def register(self, path, content, entries=1):
        row = {"path": PATH, "sha256": hashlib.sha256(content).hexdigest(), "source": "s", "license": "l",
               "entries": entries, "bytes": len(content), "credits": ["c"]}
        with open(path, "w", encoding="utf-8") as target:
            target.write(build._registry_text([row]))

    def test_identical_build_has_no_differences(self):
        self.assertEqual(verify_bundled.differences(self.out, self.root), [])

    def test_a_changed_file_is_reported(self):
        self.commit(b"other")
        self.assertEqual(verify_bundled.differences(self.out, self.root), [PATH + " differs from the rebuilt file"])

    def test_a_stale_registry_field_is_reported(self):
        self.register(os.path.join(self.root, "contracts", "assets.toml"), b"built", entries=2)
        self.assertEqual(
            verify_bundled.differences(self.out, self.root),
            [PATH + ": contracts/assets.toml has a different entries"],
        )


if __name__ == "__main__":
    unittest.main()
