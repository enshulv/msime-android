import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))

import gen_opencc_tables as tables


class RegionalPhraseTest(unittest.TestCase):
    def test_parses_values_and_skips_comments(self):
        self.assertEqual(tables.parse("# c\n\n发\t發 髮\r\n"), {"发": ["發", "髮"]})

    def test_converts_by_longest_match(self):
        table = {"乾": ["干"], "乾隆": ["乾隆"]}
        self.assertEqual(tables.convert("乾隆乾", table, 2), "乾隆干")

    def test_keeps_long_keys_and_maps_them_back(self):
        found = tables.project_regional_phrases(
            [{"伊利諾伊州": ["x"], "網路": ["y"]}], {}, {"諾": ["诺"]})
        self.assertEqual(found, {"伊利诺伊州": "伊利諾伊州"})

    def test_rejects_two_sources_for_one_key(self):
        with self.assertRaises(ValueError):
            tables.project_regional_phrases([{"甲乙麵": ["x"], "甲乙面": ["y"]}], {}, {"麵": ["面"]})


if __name__ == "__main__":
    unittest.main()
