import os
import struct
import sys
import tempfile
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.dirname(HERE))

import convert
import packed

ASSETS = os.path.join(HERE, "..", "..", "..", "app", "src", "main", "assets", "dict")

PUBLISHED = {
    "pinyin": "d434274778f90e4fcd75a2d57619ecd01fd65f3c3b07135dfc30469b9fff7bb5",
    "english": "05806e5bba0b80df7ce491b22a40e014f995d45e0528ab8ca864ec5c52eca8a5",
    "wubi86": "80f336226664c16d0de96cb54218903c30413425543265b3f7d8609cc88647da",
    "wubi98": "456166a40f3ad1a31e52e7c632e04f70f74428362f2f1335c05fdde9823d2927",
    "wubixsj": "e231200678c29795572166f210cbacc96c0b92713a20caacbf619041cf10e5c7",
    "zhuyin": "7ee99f2a32c0eae2219aeb0d6474e06964d6358c0acd70656a2ce16fa580b869",
}


def write_old(path, rows):
    with open(path, "wb") as out:
        out.write(b"MSIME_D1" + struct.pack("<II", 1, len(rows)))
        for code, initials, text, weight in rows:
            for field in (code, initials, text):
                raw = field.encode("utf-8")
                out.write(struct.pack("<H", len(raw)) + raw)
            out.write(struct.pack("<i", weight))


class Content(unittest.TestCase):
    def test_bundled_dictionaries_hold_exactly_what_was_published(self):
        for name, expected in PUBLISHED.items():
            with self.subTest(name):
                self.assertEqual(convert.new_digest(os.path.join(ASSETS, name + ".msd")), expected)

    def test_repacking_keeps_codes_initials_weights_and_order(self):
        rows = [("ni'hao", "nh", "拟好", 20), ("nan'hai", "nh", "男孩", 700), ("ni'hao", "nh", "你好", 500),
                ("ni", "", "尼", 900), ("ni", "", "你", 900)]
        with tempfile.TemporaryDirectory() as scratch:
            old, new = os.path.join(scratch, "a.dict"), os.path.join(scratch, "a.msd")
            write_old(old, rows)
            packed.write(new, convert.records(convert.read_old(old)))
            self.assertEqual(convert.old_digest(old), convert.new_digest(new))
            self.assertEqual([entry.text for entry in packed.read(new)], ["男孩", "你", "尼", "你好", "拟好"])
            self.assertEqual(packed.read_aliases(new), {"nh": ["男孩", "你好", "拟好"]})

    def test_a_changed_weight_changes_the_digest(self):
        with tempfile.TemporaryDirectory() as scratch:
            old, new = os.path.join(scratch, "a.dict"), os.path.join(scratch, "a.msd")
            write_old(old, [("ni", "n", "你", 900)])
            packed.write(new, convert.records([("ni", "n", "你", 901)]))
            self.assertNotEqual(convert.old_digest(old), convert.new_digest(new))


if __name__ == "__main__":
    unittest.main()
