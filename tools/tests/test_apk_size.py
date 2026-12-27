import contextlib
import io
import os
import tempfile
import unittest
import zipfile

from support import ROOT

import apk_size


class ApkSizeTest(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.folder = folder.name

    def package(self, *entries):
        path = os.path.join(self.folder, "app.apk")
        with zipfile.ZipFile(path, "w") as archive:
            for name, size in entries:
                archive.writestr(name, b"x" * size)
        return path

    def contract(self, limit):
        path = os.path.join(self.folder, "package.toml")
        with open(path, "w", encoding="utf-8") as handle:
            handle.write(f"[apk]\nmax_bytes = {limit}\n")
        return path

    def run_check(self, apk, limit):
        out = io.StringIO()
        with contextlib.redirect_stdout(out):
            status = apk_size.main([apk], self.contract(limit))
        return status, out.getvalue()

    def test_a_package_at_the_limit_passes(self):
        apk = self.package(("classes.dex", 1000))

        status, printed = self.run_check(apk, os.path.getsize(apk))

        self.assertEqual(0, status)
        self.assertNotIn("classes.dex", printed)

    def test_one_byte_over_the_limit_fails_and_names_the_largest_entries_first(self):
        apk = self.package(*[(f"entry{size}", size) for size in range(1, 11)])

        status, printed = self.run_check(apk, os.path.getsize(apk) - 1)

        self.assertEqual(1, status)
        names = [line.split()[-1] for line in printed.splitlines() if "entry" in line]
        self.assertEqual([f"entry{size}" for size in range(10, 2, -1)], names)

    def test_the_repository_states_a_limit_and_the_build_job_checks_it(self):
        with open(os.path.join(ROOT, ".github", "workflows", "ci.yml"), encoding="utf-8") as handle:
            job = handle.read().split("\n  android:\n", 1)[1].split("\n  unit:\n", 1)[0]

        self.assertIn("python3 tools/apk_size.py app/build/outputs/apk/debug/app-debug.apk", job)
        self.assertTrue(os.path.isfile(apk_size.CONTRACT))


if __name__ == "__main__":
    unittest.main()
