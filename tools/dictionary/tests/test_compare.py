import os
import sys
import tempfile
import unittest

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

import compare
import legacy
import packed


def entry(code, text, weight):
    return packed.Entry(code, text, weight, 0, None)


class Comparison(unittest.TestCase):
    def test_reports_missing_words_and_why_each_first_choice_moved(self):
        old = [entry("jia", "甲", 5), entry("jia", "丢", 1), entry("yi", "乙", 5), entry("bing", "丙", 5)]
        new = [entry("jia", "假", 9), entry("jia", "甲", 5), entry("yi", "一", 5), entry("yi", "乙", 5), entry("bing", "丙", 5)]
        missing, totals, differences = compare.compare("wubi", old, new, {})
        self.assertEqual(missing, [("jia", "丢")])
        self.assertEqual(totals, {"code": 3})
        self.assertEqual(
            sorted((key, was, now, reason) for _, key, was, _, now, _, reason in differences),
            [("jia", "甲", "假", "another word outweighs the old first one"), ("yi", "乙", "一", "equal weight, different tie order")],
        )

    def test_initials_view_follows_the_stored_alias_order_and_skips_letter_words(self):
        old = [entry("jia", "甲", 5), entry("t'xu", "T恤", 5)]
        new = [entry("jia", "甲", 5), entry("ju", "具", 9)]
        missing, _, differences = compare.compare("pinyin", old, new, {"j": ["具", "甲"]})
        self.assertEqual(missing, [])
        self.assertEqual([(view, was, now) for view, _, was, _, now, _, _ in differences], [("initials", "甲", "具")])

    def test_old_format_round_trips_through_its_reader(self):
        rows = [entry("ni'hao", "你好", 7), entry("ni", "你", 9)]
        with tempfile.TemporaryDirectory() as directory:
            path = os.path.join(directory, "a.dict")
            legacy.write(path, rows)
            self.assertEqual(sorted(legacy.read(path)), sorted(rows))


if __name__ == "__main__":
    unittest.main()
