import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

import packed
import wubi


def ranked(records, code):
    chosen = [r for r in records if r.code == code]
    return [r.text for r in sorted(chosen, key=lambda r: (r.priority, -r.weight, r.text))]


class Wubi(unittest.TestCase):
    def test_unweighted_tables_rank_by_line_order_above_the_supplement(self):
        got = wubi.records(
            ordered=[["工\taaaa", "藏匿\taaaa"], ["[Data]", "aaaa 工", "aaaa 㠭"]],
            weighted=[["茉莉花茶\taaaa\t9"]],
        )
        self.assertEqual(ranked(got, "aaaa"), ["工", "藏匿", "㠭", "茉莉花茶"])
        self.assertEqual(len(got), 4)

    def test_weighted_tables_merge_by_weight_and_keep_every_pair(self):
        got = wubi.records(weighted=[["工\ta\t20", "戈\ta\t10"], ["# x", "戈\ta\t30"]])
        self.assertEqual([(r.text, r.weight) for r in sorted(got, key=lambda r: -r.weight)], [("戈", 30), ("工", 20)])

    def test_single_character_table_is_ranked_by_its_weights_and_drops_words(self):
        lines = ["# c", "---", "name: x", "columns:", "  - text", "...", "戈\ta\t500\tab", "工\ta\t200000\tab", "菚\taa\t16", "工人\taw\t5"]
        got = wubi.records(ordered=[wubi.single_characters(lines)], weighted=[["工具\ta\t9"]])
        self.assertEqual([(t, r.weight) for t in ranked(got, "a") for r in got if (r.code, r.text) == ("a", t)], [("工", 20), ("戈", 10), ("工具", 9)])
        self.assertEqual(ranked(got, "aa"), ["菚"])
        self.assertNotIn("aw", {r.code for r in got})

    def test_fcitx_header_is_not_read_as_entries(self):
        got = wubi.records(ordered=[["KeyCode=ab", "Length=4", "[Rule]", "e2=p11+p12", "[Data]", "a 工"]])
        self.assertEqual([(r.code, r.text) for r in got], [("a", "工")])


    def test_completion_keeps_the_shipped_table_and_adds_only_missing_codes_of_common_characters(self):
        shipped = [packed.Entry("wg", "他", 7, 0, None), packed.Entry("wg", "仈", 3, 0, None)]
        original = ["仈\twg", "他\twg", "但\twg", "但\twjg", "㑃\twx", "但是\twj"]
        got = wubi.completion(shipped, original, {"他", "但"})
        self.assertEqual(
            sorted((r.code, r.text, r.weight) for r in got),
            [("wg", "仈", 3), ("wg", "他", 7), ("wg", "但", 10), ("wjg", "但", 10)],
        )


if __name__ == "__main__":
    unittest.main()
