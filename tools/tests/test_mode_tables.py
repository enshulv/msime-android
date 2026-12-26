import contextlib
import io
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
sys.path.insert(0, str(Path(__file__).resolve().parent.parent / "dictionary"))

import build_mode_tables as tables
import packed

SOURCES = {
    "wanxiang_symbols.yaml": "\nsymbols:\n  '/sj': [△]\n",
    "symbol-names.tsv": "",
    "codex_sym.txt": "",
    "chaizi-jt.txt": "好\t女 子\n奸\t女 干\n",
    "pinyin.txt": "U+597D: hǎo\nU+5978: jiān\nU+5973: nǚ\nU+5B50: zǐ\nU+5E72: gān\n",
}


class ModeTablesTest(unittest.TestCase):
    def test_orders_radicals_by_the_character_weights_of_the_packed_dictionary(self):
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            packed.write(root / "pinyin.msd", [packed.Record("hao", "好", 900), packed.Record("jian", "奸", 20),
                                               packed.Record("hao'ren", "好人", 5000)])
            arguments = ["build_mode_tables.py", "--cache", str(root / "cache"), "--out", str(root),
                         "--dictionary", str(root / "pinyin.msd")]
            with mock.patch.object(sys, "argv", arguments), \
                    mock.patch.object(tables, "fetch", lambda name, cache: SOURCES[name]), \
                    contextlib.redirect_stdout(io.StringIO()):
                tables.main()
            self.assertEqual((root / "radical.tsv").read_text(encoding="utf-8"),
                             "nvzi\t好\t900\thǎo\nnvgan\t奸\t20\tjiān\n")
            self.assertEqual((root / "symbol_codes.tsv").read_text(encoding="utf-8"), "sj\t△\t1\n")


if __name__ == "__main__":
    unittest.main()
