import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

import english


def ranked(records, code):
    chosen = [r for r in records if r.code == code]
    return [r.text for r in sorted(chosen, key=lambda r: (r.priority, -r.weight, r.text))]


def by_text_code(records):
    return {r.code: r.text for r in records}


class English(unittest.TestCase):
    def test_code_is_the_typed_key_and_lowercase_variant_comes_first(self):
        got = english.records(
            [["China china", "china china", "# aac aac", "ice cream icecream", "iPhone 15 iPhone 4"], ["China"]],
            ["china\t124", "icecream\t7"],
        )
        self.assertEqual(ranked(got, "china"), ["china", "China"])
        self.assertEqual(ranked(got, "icecream"), ["ice cream"])
        self.assertEqual(ranked(got, "iphone"), ["iPhone 15"])
        self.assertEqual({r.weight for r in got if r.code == "china"}, {124})
        self.assertNotIn("aac", {r.code for r in got})

    def test_custom_table_gives_key_then_spelling(self):
        got = english.records([], ["asr\t9"], custom=["webview\twebview2\t1", "asr\tASR\t1"])
        self.assertEqual(sorted((r.code, r.text, r.weight) for r in got), [("asr", "ASR", 9), ("webview", "webview2", 0)])

    def test_ipa_marks_stress_only_on_polysyllables(self):
        got = by_text_code(english.phonetics(["test T EH1 S T", "hello HH AH0 L OW1", "test(2) T EH2 S", "extra EH1 K S T R AH0 # x"], {"test", "hello", "extra"}))
        self.assertEqual(got, {"test": "tɛst", "hello": "həˈloʊ", "extra": "ˈɛkstrə"})

    def test_words_ecdict_marks_as_frequent_or_examined_are_listed(self):
        unmarked = {"frq": "0", "bnc": "0", "tag": "", "oxford": "", "collins": "0"}
        rows = [dict(unmarked, word="FAQ", frq="3"), dict(unmarked, word="bnc", bnc="9"), dict(unmarked, word="exam", tag="cet4"),
                dict(unmarked, word="core", oxford="1"), dict(unmarked, word="star", collins="2"), dict(unmarked, word="nobody"),
                dict(unmarked, word="café", frq="5")]
        self.assertEqual(english.marked_words(rows), {"faq", "bnc", "exam", "core", "star"})

    def test_gloss_keeps_two_chinese_headwords_without_tags(self):
        rows = [{"word": "Test", "translation": "n. 测试, 试验; 考验\\nvt. 检验\\n[计] 测试"}, {"word": "zz", "translation": "[网络] abc"}]
        got = english.glosses(rows, {"test", "zz"})
        self.assertEqual([(r.code, r.text) for r in got], [("test", "测试；试验")])

    def test_hand_written_english_glosses_replace_the_ones_taken_from_ecdict(self):
        base = [english.packed.Record("can", "装罐；罐头", 0), english.packed.Record("test", "测试", 0)]
        got = english.override_glosses(base, ["# c", "can\t能；可以", "rss\t订阅源"])
        self.assertEqual(sorted((r.code, r.text) for r in got), [("can", "能；可以"), ("rss", "订阅源"), ("test", "测试")])

    def test_reverse_glosses_only_cover_known_chinese_words_and_prefer_common_english(self):
        rows = [
            {"word": "assay", "translation": "n. 试验", "frq": "9000", "bnc": "0"},
            {"word": "trial", "translation": "n. 试验", "frq": "900", "bnc": "0"},
            {"word": "rare", "translation": "n. 试验", "frq": "0", "bnc": "0"},
            {"word": "obscure", "translation": "n. 试验", "frq": "30000", "bnc": "0"},
            {"word": "test", "translation": "n. 测试, 试验\\nv. 试验", "frq": "300", "bnc": "0"},
        ]
        got = english.chinese_glosses(rows, {"试验"})
        self.assertEqual(ranked(got, "试验"), ["trial", "assay"])
        self.assertEqual({r.code for r in got}, {"试验"})

    def test_a_line_with_no_chinese_meaning_adds_nothing_when_every_word_is_wanted(self):
        class Every:
            def __contains__(self, word):
                return True

        rows = [{"word": "trial", "translation": "n. 试验\\n[网络] abc", "frq": "9", "bnc": "0"}]
        self.assertEqual({r.code for r in english.chinese_glosses(rows, Every())}, {"试验"})

    def test_only_the_meaning_a_line_leads_with_counts(self):
        rows = [
            {"word": "get", "translation": "v. 得到, 成为", "frq": "10", "bnc": "0"},
            {"word": "become", "translation": "v. 成为", "frq": "90", "bnc": "0"},
        ]
        self.assertEqual(ranked(english.chinese_glosses(rows, {"成为"}), "成为"), ["become"])

    def test_abbreviations_inflections_single_letters_and_slang_never_stand_for_a_chinese_word(self):
        rows = [
            {"word": word, "translation": line, "frq": "1", "bnc": "0"}
            for word, line in (("UN", "n. 东西"), ("D", "n. 东西"), ("jk", "n. 东西"), ("ciao", "int. 东西"), ("stuff", "abbr. 东西"))
        ] + [
            {"word": "things", "translation": "n. 东西", "frq": "2", "bnc": "0", "exchange": "0:thing/1:s"},
            {"word": "thing", "translation": "n. 东西", "frq": "500", "bnc": "0", "exchange": "s:things"},
        ]
        self.assertEqual(ranked(english.chinese_glosses(rows, {"东西"}), "东西"), ["thing"])


class Phrases(unittest.TestCase):
    def test_only_letters_are_typed_and_order_is_the_lowercase_dictionary_order(self):
        got = english.phrases(["# h", "Ice-cream soda\t汽水", "ice cream\t冰淇淋", "'s Gravenhage"])
        self.assertEqual(ranked(got, "icecream"), ["ice cream"])
        rows = sorted(got, key=lambda r: -r.weight)
        self.assertEqual([(r.code, r.text, r.note) for r in rows][:2], [("sgravenhage", "'s Gravenhage", None), ("icecream", "ice cream", "冰淇淋")])


class ScowlArchive(unittest.TestCase):
    def test_takes_common_levels_of_the_chosen_spellings_only(self):
        import io
        import tarfile
        import tempfile

        members = {"english-words.10": "the\n", "british-words.70": "colour\n", "american-words.80": "rarity\n", "canadian-words.10": "eh\n"}
        with tempfile.TemporaryDirectory() as directory:
            path = os.path.join(directory, "s.tar.gz")
            with tarfile.open(path, "w:gz") as archive:
                for name, text in members.items():
                    data = text.encode("latin-1")
                    info = tarfile.TarInfo("scowl-x/final/" + name)
                    info.size = len(data)
                    archive.addfile(info, io.BytesIO(data))
            self.assertEqual(english.scowl_words(path), {"the", "colour"})


class ExtendedGlosses(unittest.TestCase):
    def test_hand_written_rows_replace_and_machine_rows_only_fill_gaps(self):
        base = [english.packed.Record("试验", "trial", 2), english.packed.Record("测试", "test", 2)]
        got = english.extend_chinese_glosses(base, ["试验\tmachine", "华科\tHUST", "外面\toutside", "华科大\tauto", "# c", "华科大\tHuazhong"], {"试验", "测试", "华科", "华科大"}, custom=["测试\tquiz"])
        self.assertEqual(sorted((r.code, r.text) for r in got), [("华科", "HUST"), ("华科大", "auto"), ("测试", "quiz"), ("试验", "trial")])


class CodesTest(unittest.TestCase):
    def test_listed_words_are_looked_up_in_lowercase_and_ranks_are_dropped(self):
        self.assertEqual(english.codes([["Test 12", "hello", "caf\u00e9"]]), {"test", "hello"})


if __name__ == "__main__":
    unittest.main()
