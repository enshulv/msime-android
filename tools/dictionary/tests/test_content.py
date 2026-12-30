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
    "english": "05806e5bba0b80df7ce491b22a40e014f995d45e0528ab8ca864ec5c52eca8a5",
    "wubi86": "80f336226664c16d0de96cb54218903c30413425543265b3f7d8609cc88647da",
    "wubixsj": "e231200678c29795572166f210cbacc96c0b92713a20caacbf619041cf10e5c7",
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

    def test_the_bundled_tables_hold_the_phrases_and_characters_the_earlier_release_lacked(self):
        for name, wanted in (
            ("pinyin", {("na'yi'jia", "哪一家"), ("wan'dian'liao", "晚点聊"), ("zhe'zhen", "这阵"), ("zhu'jiao", "主角"), ("guan'ka", "关卡")}),
            ("wubi98", {("wjg", "但"), ("vbn", "她"), ("wfc", "会")}),
        ):
            with self.subTest(name):
                entries = packed.read(os.path.join(ASSETS, name + ".msd"))
                found = {(e.code, e.text) for e in entries if (e.code, e.text) in wanted}
                self.assertEqual(wanted - found, set())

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
