import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

import radicals
import symbols
import syllables


def ranked(records, code):
    chosen = [r for r in records if r.code == code]
    return [r.text for r in sorted(chosen, key=lambda r: (r.priority, -r.weight, r.text))]


class Radicals(unittest.TestCase):
    def test_code_joins_component_readings_and_keeps_two_character_readings(self):
        readings = ["U+65E5: rì  # 日", "U+6676: jīng,qíng,jìng  # 晶", "U+5973: nǚ  # 女", "U+597D: hǎo  # 好", "U+5B50: zǐ  # 子"]
        got = radicals.records(["晶\t日 日 日", "好\t女 子\t女 丨"], readings, {"晶": 5})
        rows = sorted((r.code, r.text, r.weight, r.note) for r in got)
        self.assertEqual(rows, [("nvzi", "好", 0, "hao"), ("ririri", "晶", 5, "jing qing")])


class Symbols(unittest.TestCase):
    YAML = [
        "symbol_table:",
        "  full_shape:",
        "    '/no': [x]",
        "symbols:",
        "  symbols:",
        "    '/xl': [α, β, ',']",
        "    '/1': [一, ➀, ①]",
        "    '/a1': [q]",
        "    # Emoji 分类",
        "    '/edw': [🐶]",
    ]
    NAMES = ["# c", "点\tdian\t·", "派\tpai\tπ", "顿\tdun\t、", "正负\tzheng'fu\t± +-", "alpha\t-\tα"]
    CODEX = ["# c", "arrow.r\t→", "angle.l\t⟨", "Alpha.x1\tΑ"]

    def rows(self):
        return symbols.records(self.YAML, self.CODEX, self.NAMES)

    def test_groups_numbers_names_and_typst_names_become_letter_codes(self):
        got = self.rows()
        self.assertEqual(ranked(got, "xl"), ["α", "β", ","])
        self.assertEqual(ranked(got, "yi"), ["一", "①"])
        self.assertEqual(ranked(got, "zhengfu"), ["±", "+-"])
        self.assertEqual(ranked(got, "arrowr"), ["→"])
        self.assertEqual(ranked(got, "dian"), ["·"])
        self.assertEqual(ranked(got, "alpha"), ["α"])
        self.assertEqual({r.code for r in got}, {"xl", "yi", "zhengfu", "dian", "alpha", "arrowr", "anglel"})

    def test_mixable_needs_two_letters_and_digit_readings_only_allow_enclosed_forms(self):
        flags = {(r.code, r.text): r.flags for r in self.rows()}
        self.assertEqual((flags["yi", "一"], flags["yi", "①"], flags["xl", "α"], flags["arrowr", "→"]), (0, 1, 1, 1))


class Syllables(unittest.TestCase):
    def test_frequencies_are_summed_without_tones_and_missing_syllables_count_one(self):
        unihan = ["# c", "U+4E00\tkHanyuPinlu\tyī(30) yí(2)", "U+5973\tkHanyuPinlu\tnǚ(7)", "U+4E01\tkMandarin\tdīng", "U+4E02\tkHanyuPinlu\tlüè(4)"]
        self.assertEqual(syllables.table(unihan), [("ding", 1), ("lve", 4), ("nv", 7), ("yi", 32)])


if __name__ == "__main__":
    unittest.main()
