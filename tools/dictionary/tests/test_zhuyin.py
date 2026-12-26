import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

import zhuyin


class Zhuyin(unittest.TestCase):
    def test_missing_counts_are_filled_from_the_occurrence_table(self):
        got = zhuyin.records(
            counted=[["# dc:title,x,", "dc:rights,y,", "八,27,ㄅㄚ", "把,0,ㄅㄚˋ"]],
            uncounted=[["八八,0,ㄅㄚ ㄅㄚ", "八,0,ㄅㄚ"]],
            occurrences=["八八 9", "八 100", "把 500"],
        )
        self.assertEqual(
            sorted((r.code, r.text, r.weight) for r in got),
            [("ㄅㄚ", "八", 27), ("ㄅㄚ ㄅㄚ", "八八", 9), ("ㄅㄚˋ", "把", 0)],
        )

    def test_same_reading_and_word_from_two_tables_appears_once(self):
        got = zhuyin.records([["八,0,ㄅㄚ"], ["八,3,ㄅㄚ"]], [], [])
        self.assertEqual([(r.text, r.weight) for r in got], [("八", 3)])


if __name__ == "__main__":
    unittest.main()
