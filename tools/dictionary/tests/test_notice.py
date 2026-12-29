import os
import re
import sys
import tomllib
import unittest

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

import notice

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__)))))


def read(path):
    with open(os.path.join(ROOT, path), encoding="utf-8") as handle:
        return handle.read()


REGISTRY = """[[asset]]
path = "a/one.msd"
credits = ["甲 \\"引号\\"", "乙"]

[[asset]]
path = "a/two.msd"
credits = ["乙"]

[[asset]]
path = "a/none.txt"
"""


class Section(unittest.TestCase):
    def test_each_credit_is_listed_once_with_the_files_using_it(self):
        self.assertEqual(
            "- 乙\n  用于：one.msd、two.msd\n- 甲 \"引号\"\n  用于：one.msd\n",
            notice.section(REGISTRY),
        )

    def test_only_the_text_between_the_markers_is_replaced(self):
        text = "前\n%s\n旧\n%s\n后\n" % (notice.BEGIN, notice.END)
        self.assertEqual("前\n%s\n新\n%s\n后\n" % (notice.BEGIN, notice.END), notice.replace(text, "新\n"))

    def test_a_notice_without_markers_is_refused(self):
        with self.assertRaises(ValueError):
            notice.replace("前\n后\n", "新\n")


class Committed(unittest.TestCase):
    def test_the_notice_file_matches_the_registry(self):
        text = read("NOTICE.md")
        self.assertEqual(text, notice.replace(text, notice.section(read("contracts/assets.toml"))))

    def test_every_credit_of_the_registry_is_in_the_notice_file(self):
        text = read("NOTICE.md")
        credits = [c for a in tomllib.loads(read("contracts/assets.toml"))["asset"] for c in a.get("credits", [])]
        self.assertTrue(credits)
        self.assertEqual([], [c for c in credits if c not in text])

    def test_the_package_carries_the_text_of_every_credited_license(self):
        shipped = set(re.findall(r'rootProject\.file\("([^"]+)"\)', read("app/build.gradle.kts")))
        for asset in tomllib.loads(read("contracts/assets.toml"))["asset"]:
            if not asset.get("credits") or asset["license"] == "unknown":
                continue
            for license_name in asset["license"].split(" AND "):
                with self.subTest(asset=asset["path"], license=license_name):
                    self.assertIn(license_name, notice.LICENSE_TEXTS)
                    for path in notice.LICENSE_TEXTS[license_name]:
                        self.assertIn(path, shipped)
                        self.assertTrue(os.path.isfile(os.path.join(ROOT, path)), path)

    def test_every_shipped_file_with_a_known_license_is_named_in_the_notice_file(self):
        text = read("NOTICE.md")
        shipped = [a["path"] for a in tomllib.loads(read("contracts/assets.toml"))["asset"]
                   if a["path"].startswith("app/src/main/") and a["license"] != "unknown"]
        directories = ("app/src/main/assets/opencc/", "app/src/main/assets/sounds/")
        unnamed = [path for path in shipped
                   if path.rsplit("/", 1)[-1] not in text
                   and not any(path.startswith(d) and d in text for d in directories)]
        self.assertTrue(shipped)
        self.assertEqual([], unnamed, "在 NOTICE.md 点名这些文件，或在 assets.toml 加 credits 后跑 tools/dictionary/notice.py")

    def test_each_gnu_license_points_at_its_own_text(self):
        titles = {
            "GPL-3.0": ("GNU GENERAL PUBLIC LICENSE", "Version 3"),
            "GPL-3.0-only": ("GNU GENERAL PUBLIC LICENSE", "Version 3"),
            "GPL-3.0-or-later": ("GNU GENERAL PUBLIC LICENSE", "Version 3"),
            "LGPL-2.1-or-later": ("GNU LESSER GENERAL PUBLIC LICENSE", "Version 2.1"),
        }
        for license_name, (title, version) in titles.items():
            with self.subTest(license=license_name):
                self.assertIn(license_name, notice.LICENSE_TEXTS)
                head = read(notice.LICENSE_TEXTS[license_name][0])[:200]
                self.assertIn(title, head)
                self.assertIn(version, head)

    def test_the_permission_notices_name_their_holders(self):
        text = read("licenses/dictionary-data.txt")
        for holder in (
            "Copyright (c) 2011-2026 Mengjuei Hsieh et al.",
            "Copyright (c) 2025 Linwei",
            "Copyright (C) 1993-2015 Carnegie Mellon University",
            "Copyright (c) 1999 TaBE Project.",
            "Copyright (c) 1999 Pai-Hsiang Hsiao.",
            "Copyright (c) 1999 Computer Systems and Communication Lab,",
            "Copyright (c) 2025 libchewing Core Team",
            "by Kevin Atkinson",
            "Unicode, Inc.",
        ):
            with self.subTest(holder=holder):
                self.assertIn(holder, text)


if __name__ == "__main__":
    unittest.main()
