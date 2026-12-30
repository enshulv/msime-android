import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

import pinyin
import letters


def ranked(records, code):
    chosen = [r for r in records if r.code == code]
    return [r.text for r in sorted(chosen, key=lambda r: (r.priority, -r.weight, r.text))]


def by_text(records):
    return {r.text: r for r in records}


class Pinyin(unittest.TestCase):
    def test_comments_are_skipped_and_the_heaviest_duplicate_wins(self):
        got = pinyin.records(["# word\tpinyin\tweight", "你好\tni'hao\t5", ""], ["你好\tni'hao\t1", "拟\tni\t3"])
        self.assertEqual([(r.code, r.text, r.weight) for r in got], [("ni'hao", "你好", 5), ("ni", "拟", 3)])

    def test_jianpin_alias_is_the_first_letter_of_each_syllable(self):
        got = pinyin.records(["中国\tzhong'guo\t9"])
        self.assertEqual(got[0].aliases, ("zg",))

    def test_words_containing_latin_letters_stay_out(self):
        self.assertEqual(pinyin.records(["T恤\tT'xu\t0", "80式\t80'shi\t0"])[0].text, "80式")
        self.assertEqual(len(pinyin.records(["T恤\tT'xu\t0", "80式\t80'shi\t0"])), 1)

    def test_syllabic_nasals_are_also_reachable_as_en_and_eng(self):
        got = pinyin.records(["嗯\tn\t7", "嗯\tng\t4", "嗯哼\tn'heng\t2", "呒\tm\t1"])
        self.assertEqual(
            sorted((r.code, r.text, r.weight) for r in got),
            [("en", "嗯", 7), ("en'heng", "嗯哼", 2), ("eng", "嗯", 4), ("m", "呒", 1), ("me", "呒", 1), ("n", "嗯", 7), ("n'heng", "嗯哼", 2), ("ng", "嗯", 4)],
        )

    def test_a_listed_letter_word_keeps_only_the_reading_it_was_listed_with(self):
        got = pinyin.records(["NX系\tn'x'xi\t5"], latin=frozenset({("n'x'xi", "NX系")}))
        self.assertEqual([r.code for r in got], ["n'x'xi"])

    def test_pinned_first_choice_outranks_heavier_and_alphabetically_earlier_words(self):
        got = pinyin.records(["甲\tjia\t9", "乙\tjia\t1"], pins={("jia", "乙")})
        self.assertEqual(ranked(got, "jia"), ["乙", "甲"])

    def test_pinned_initials_choice_leads_its_jianpin_only(self):
        got = pinyin.records(["甲\tjia\t9", "乙\tju\t9"], initial_pins={("j", "甲")})
        self.assertEqual({r.text: r.alias_priority for r in got}, {"甲": 0, "乙": 1})

    def test_only_words_above_the_threshold_or_on_the_retention_list_are_kept(self):
        got = pinyin.records(
            ["甲\tjia\t100", "乙\tyi\t101", "丙\tbing\t1"], weight_above=100, keep=frozenset({("bing", "丙")})
        )
        self.assertEqual(sorted(r.text for r in got), ["丙", "乙"])

    def test_malformed_line_stops_the_build(self):
        with self.assertRaises(ValueError):
            pinyin.records(["甲\tjia"])


class Letters(unittest.TestCase):
    def test_letter_segments_are_split_and_the_code_is_what_gets_typed(self):
        got = by_text(letters.records(["T恤\tT'xù", "卡拉OK\tkǎ'lā'OK", "绿V\tlǜ'V"]))
        self.assertEqual((got["T恤"].code, got["T恤"].note), ("txu", "t'xu"))
        self.assertEqual((got["卡拉OK"].code, got["卡拉OK"].note), ("kalaok", "ka'la'o'k"))
        self.assertEqual(got["绿V"].note, "lv'v")

    def test_a_letter_run_may_be_read_whole_split_or_in_another_case(self):
        got = by_text(letters.records(["PPT模板\tP'PT'mú'bǎn", "Nabla算子\tnabla'suàn'zǐ"]))
        self.assertEqual(got["PPT模板"].note, "p'p't'mu'ban")
        self.assertEqual(got["Nabla算子"].code, "nablasuanzi")

    def test_the_rime_header_is_skipped(self):
        source = ["# Rime dictionary", "---", "name: mixed", "sort: original", "...", "T恤\tT'xù"]
        self.assertEqual([r.text for r in letters.records(source)], ["T恤"])

    def test_digits_symbols_pure_words_and_mismatched_readings_are_dropped(self):
        rows = ["3C认证\t3C'ren'zheng", "USB-C\tUSB'C", "Wifi\tWifi", "中文\tzhong'wen", "B超\tB",
                "B超\tB'chāo'chāo", "B超\tC'chāo", "http://\thttp"]
        self.assertEqual(letters.records(rows), [])

    def test_rank_follows_weight_then_file_order(self):
        got = letters.records(["A甲\tA'jiǎ", "A贾\tA'jiǎ", "A假\tA'jiǎ\t5"])
        self.assertEqual(ranked(got, "ajia"), ["A假", "A甲", "A贾"])

    def test_licence_plates_only_match_whole_input(self):
        got = by_text(letters.records(["浙E\tzhè'E", "浙a\tzhè'a", "T恤\tT'xù"]))
        self.assertEqual((got["浙E"].flags, got["浙a"].flags, got["T恤"].flags), (1, 0, 0))


if __name__ == "__main__":
    unittest.main()
