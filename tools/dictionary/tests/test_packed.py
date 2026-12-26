import os
import sys
import tempfile
import unittest

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

import packed

SAMPLE = [
    packed.Record("ni'hao", "你好", 500, aliases=("nh",)),
    packed.Record("ni'hao", "拟好", 20, aliases=("nh",)),
    packed.Record("ni", "你", 900),
    packed.Record("ni", "尼", 900),
    packed.Record("nan'hai", "男孩", 700, aliases=("nh",)),
    packed.Record("ma", "妈", 30, flags=1, note="ma1"),
]


class PackedRoundTrip(unittest.TestCase):
    def write(self, records, directory, name="a.msd"):
        path = os.path.join(directory, name)
        count = packed.write(path, records)
        return path, count

    def test_entries_come_back_grouped_by_code_and_ranked_by_weight_then_text(self):
        with tempfile.TemporaryDirectory() as directory:
            path, count = self.write(SAMPLE, directory)
            self.assertEqual(count, 6)
            got = [(e.code, e.text, e.weight) for e in packed.read(path)]
        self.assertEqual(
            got,
            [
                ("ma", "妈", 30),
                ("nan'hai", "男孩", 700),
                ("ni", "你", 900),
                ("ni", "尼", 900),
                ("ni'hao", "你好", 500),
                ("ni'hao", "拟好", 20),
            ],
        )

    def test_flags_and_note_survive(self):
        with tempfile.TemporaryDirectory() as directory:
            path, _ = self.write(SAMPLE, directory)
            entry = next(e for e in packed.read(path) if e.text == "妈")
        self.assertEqual((entry.flags, entry.note), (1, "ma1"))

    def test_output_does_not_depend_on_input_order(self):
        with tempfile.TemporaryDirectory() as directory:
            first, _ = self.write(SAMPLE, directory, "a.msd")
            second, _ = self.write(list(reversed(SAMPLE)), directory, "b.msd")
            with open(first, "rb") as a, open(second, "rb") as b:
                self.assertEqual(a.read(), b.read())

    def test_priority_beats_weight_inside_one_code(self):
        records = [packed.Record("ni", "你", 900), packed.Record("ni", "尼", 1, priority=0)]
        with tempfile.TemporaryDirectory() as directory:
            path, _ = self.write(records, directory)
            self.assertEqual([e.text for e in packed.read(path)], ["尼", "你"])

    def test_alias_priority_reorders_the_alias_list_only(self):
        records = [
            packed.Record("ni", "你", 900, aliases=("n",)),
            packed.Record("nu", "女", 1, aliases=("n",), alias_priority=0),
        ]
        with tempfile.TemporaryDirectory() as directory:
            path, _ = self.write(records, directory)
            self.assertEqual(packed.read_aliases(path)["n"], ["女", "你"])

    def test_duplicate_code_and_text_is_rejected(self):
        records = [packed.Record("ni", "你", 1), packed.Record("ni", "你", 2)]
        with tempfile.TemporaryDirectory() as directory:
            with self.assertRaises(ValueError):
                self.write(records, directory)

    def test_many_keys_and_long_codes_round_trip(self):
        records = [packed.Record("k%05d" % i + "x" * (i % 300), "w%d" % (i % 700), i % 97) for i in range(3000)]
        with tempfile.TemporaryDirectory() as directory:
            path, _ = self.write(records, directory)
            got = {(e.code, e.text, e.weight) for e in packed.read(path)}
        self.assertEqual(got, {(r.code, r.text, r.weight) for r in records})

    def test_weights_beyond_32_bits_are_kept(self):
        records = [packed.Record("the", "the", 23135851162), packed.Record("of", "of", 13151942776)]
        with tempfile.TemporaryDirectory() as directory:
            path, _ = self.write(records, directory)
            self.assertEqual([e.weight for e in packed.read(path)], [13151942776, 23135851162])

    def test_header_reports_entry_count(self):
        with tempfile.TemporaryDirectory() as directory:
            path, _ = self.write(SAMPLE, directory)
            self.assertEqual(packed.entry_count(path), 6)


if __name__ == "__main__":
    unittest.main()
