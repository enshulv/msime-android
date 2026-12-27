import contextlib
import io
import os
import sqlite3
import struct
import sys
import tempfile
import unittest
from unittest import mock

TOOLS = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, TOOLS)

import build_dict  # noqa: E402


def database(path, script, rows):
    with contextlib.closing(sqlite3.connect(path)) as con:
        con.executescript(script)
        for statement, values in rows:
            con.executemany(statement, values)
        con.commit()


def words(path):
    with open(path, "rb") as handle:
        data = handle.read()
    magic, (version, count) = data[:8], struct.unpack_from("<II", data, 8)
    at, entries = 16, []
    for _ in range(count):
        texts = []
        for _ in range(3):
            (length,) = struct.unpack_from("<H", data, at)
            texts.append(data[at + 2:at + 2 + length].decode("utf-8"))
            at += 2 + length
        entries.append((*texts, struct.unpack_from("<i", data, at)[0]))
        at += 4
    assert at == len(data)
    return magic, version, entries


class ExportTest(unittest.TestCase):
    def setUp(self):
        holder = tempfile.TemporaryDirectory()
        self.addCleanup(holder.cleanup)
        self.source = os.path.join(holder.name, "source")
        self.out = os.path.join(holder.name, "out")
        os.makedirs(self.source)

    def pinyin_source(self):
        table = "create table {} (key text, value text, weight integer);"
        names = ("tbl_1_n", "tbl_2_n", "wubi86", "wubi98", "wubixsj")
        insert = "insert into {} values (?, ?, ?)"
        many = [("ni", "字%03d" % index, index) for index in range(1, 91)]
        database(
            os.path.join(self.source, "msime.db"),
            "".join(table.format(name) for name in names),
            [
                (insert.format("tbl_1_n"), many),
                (insert.format("tbl_2_n"), [("ni'hao", "你好", 5), ("ni'hao", "拟好", 9), ("ni'hao", "你好", 1),
                                            ("na'li", "", 3), ("na'ge", "那个", 2 ** 40)]),
                (insert.format("wubi86"), [("wq", "你", 3)]),
                (insert.format("wubi98"), [("wq", "您", 2)]),
                (insert.format("wubixsj"), [("wq", "伱", 1)]),
            ],
        )

    def english_source(self):
        database(
            os.path.join(self.source, "english.db"),
            "create table english_words (word text, display text, weight integer);",
            [("insert into english_words values (?, ?, ?)",
              [("Apple", "Apple", 7), ("apple", "apple", 3), ("café", "café", 9), ("Apple", "Apple", 1)])],
        )

    def run_tool(self):
        printed = io.StringIO()
        with mock.patch.object(sys, "argv", ["build_dict.py", self.source, self.out]):
            with contextlib.redirect_stdout(printed):
                status = build_dict.main()
        return status, printed.getvalue()

    def read(self, name):
        return words(os.path.join(self.out, name))

    def test_pinyin_words_keep_the_heaviest_eighty_per_key_with_initials(self):
        self.pinyin_source()
        self.assertEqual(self.run_tool()[0], 0)

        magic, version, entries = self.read("pinyin.dict")
        self.assertEqual((magic, version), (b"MSIME_D1", 1))
        singles = [entry for entry in entries if entry[0] == "ni"]
        self.assertEqual([entry[2] for entry in singles], ["字%03d" % index for index in range(90, 10, -1)])
        self.assertEqual([entry for entry in entries if entry[0] != "ni"], [
            ("na'ge", "ng", "那个", 2147483647),
            ("ni'hao", "nh", "拟好", 9),
            ("ni'hao", "nh", "你好", 5),
        ])
        self.assertEqual([entry[0] for entry in entries], sorted(entry[0] for entry in entries))

    def test_each_wubi_version_is_written_from_its_own_table(self):
        self.pinyin_source()
        self.run_tool()

        for name, value, weight in (("wubi.dict", "你", 3), ("wubi98.dict", "您", 2), ("wubixsj.dict", "伱", 1)):
            self.assertEqual(self.read(name)[2], [("wq", "", value, weight)], name)

    def test_english_words_are_keyed_in_lower_case_and_plain_ascii_only(self):
        self.pinyin_source()
        self.english_source()
        self.run_tool()

        magic, version, entries = self.read("english.dict")
        self.assertEqual((magic, version), (b"MSIME_D1", 2))
        self.assertEqual(entries, [("apple", "", "Apple", 7), ("apple", "", "apple", 3)])

    def test_sources_that_are_not_there_leave_their_files_out(self):
        self.pinyin_source()
        status, printed = self.run_tool()

        self.assertEqual(status, 0)
        self.assertIn("zhuyin.dict", printed)
        self.assertIn("others.db", printed)
        self.assertEqual(sorted(os.listdir(self.out)),
                         ["pinyin.dict", "wubi.dict", "wubi98.dict", "wubixsj.dict"])

    def test_without_arguments_it_says_how_to_call_it_and_fails(self):
        printed = io.StringIO()
        with mock.patch.object(sys, "argv", ["build_dict.py"]), contextlib.redirect_stdout(printed):
            self.assertEqual(build_dict.main(), 1)
        self.assertIn("Usage", printed.getvalue())

    def test_zhuyin_words_come_from_their_own_database(self):
        self.pinyin_source()
        database(
            os.path.join(self.source, "msime-zhuyin.db"),
            "create table entries (key text, text text, weight integer);",
            [("insert into entries values (?, ?, ?)", [("ㄋㄧˇ", "你", 4), ("ㄋㄧˇ", "妳", 2), ("ㄋㄧˇ", "你", 1)])],
        )
        self.run_tool()

        self.assertEqual(self.read("zhuyin.dict")[2], [("ㄋㄧˇ", "", "你", 4), ("ㄋㄧˇ", "", "妳", 2)])

    def test_emoji_kaomoji_and_symbol_tables_are_written_with_the_common_ones_first(self):
        self.pinyin_source()
        database(
            os.path.join(self.source, "others.db"),
            "create table emoji (emoji text, category text, sort_order integer, keywords text, pinyin text);"
            "create table emoji_pinyin (key text, emoji text, sort_order integer);"
            "create table kaomoji (pinyin text, jianpin text, kaomoji text, sort_order integer);"
            "create table kaomoji_catalog (kaomoji text, sort_order integer, keywords text);"
            "create table symbol_catalog (symbol text, category text, parent_category text, sort_order integer,"
            " keywords text);",
            [
                ("insert into emoji values (?, ?, ?, ?, ?)",
                 [("😀", "face", 2, "grin keycap:x", "xiaolian"), ("😂", "face", 1, "Joy", "")]),
                ("insert into emoji_pinyin values (?, ?, ?)", [("Xiao", "😂", 0)]),
                ("insert into kaomoji values (?, ?, ?, ?)", [("xiao", "x", "^_^", 2)]),
                ("insert into kaomoji_catalog values (?, ?, ?)", [("^o^", 1, "XIAO")]),
                ("insert into symbol_catalog values (?, ?, ?, ?, ?)",
                 [("→", "a", "箭头与图形", 1, ""), ("，", "b", "标点", 2, ""), ("。", "b", "标点", 1, ""),
                  ("?", "c", "不认识", 1, "")]),
            ],
        )
        self.run_tool()

        def lines(name):
            with open(os.path.join(self.out, name), encoding="utf-8") as handle:
                return handle.read().splitlines()

        emoji = lines("emoji.tsv")
        self.assertEqual([line for line in emoji if line.startswith("xiao\t")], ["xiao\t😂\t0"])
        for expected in ("xiaolian\t😀\t2", "xl\t😀\t2", "grin\t😀\t2", "joy\t😂\t1"):
            self.assertIn(expected, emoji)
        self.assertFalse([line for line in emoji if line.startswith("keycap")])
        self.assertEqual(lines("emoji_catalog.tsv"), ["😂\tface\t1", "😀\tface\t2"])
        self.assertEqual(lines("kaomoji.tsv"), ["x\t^_^\t2", "xiao\t^o^\t1", "xiao\t^_^\t2"])
        self.assertEqual(lines("symbols.tsv"),
                         ["标点\t￥\t0", "标点\t。\t1", "标点\t，\t2", "箭头\t→\t1"])


if __name__ == "__main__":
    unittest.main()
