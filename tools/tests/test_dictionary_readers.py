import collections
import os
import struct
import sys
import tempfile
import types
import unittest
from pathlib import Path
from unittest import mock

TOOLS = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, TOOLS)

import build_mode_tables  # noqa: E402

Entry = collections.namedtuple("Entry", "code text weight")
ENTRIES = [Entry("ni", "你", 900), Entry("ne", "你", 5), Entry("ni'hao", "你好", 500)]


def font_modules():
    names = ["fontTools", "fontTools.ttLib", "fontTools.varLib", "fontTools.subset", "fontTools.varLib.instancer"]
    modules = {name: types.ModuleType(name) for name in names}
    modules["fontTools.ttLib"].TTFont = None
    modules["fontTools.varLib"].instancer = modules["fontTools.varLib.instancer"]
    modules["fontTools"].subset = modules["fontTools.subset"]
    return modules


def old_dictionary(path):
    with open(path, "wb") as out:
        out.write(b"MSIME_D1" + struct.pack("<II", 1, len(ENTRIES)))
        for entry in ENTRIES:
            for field in (entry.code, "", entry.text):
                raw = field.encode("utf-8")
                out.write(struct.pack("<H", len(raw)) + raw)
            out.write(struct.pack("<i", entry.weight))


class BothDictionaryFormats(unittest.TestCase):
    def setUp(self):
        self.folder = tempfile.TemporaryDirectory()
        self.addCleanup(self.folder.cleanup)
        self.old = Path(self.folder.name) / "a.dict"
        self.new = Path(self.folder.name) / "a.msd"
        old_dictionary(self.old)
        self.new.write_bytes(b"MSDICT\0\0rest")
        packed = types.ModuleType("packed")
        packed.read = lambda path: iter(ENTRIES)
        patched = mock.patch.dict(sys.modules, dict(font_modules(), packed=packed))
        patched.start()
        self.addCleanup(patched.stop)

    def test_character_weights_are_the_same_from_either_format(self):
        self.assertEqual({"你": 900}, build_mode_tables.character_weights(self.old))
        self.assertEqual({"你": 900}, build_mode_tables.character_weights(self.new))

    def test_font_characters_are_the_same_from_either_format(self):
        import subset_font

        self.assertEqual("你你你好", subset_font.read_dict_values(str(self.old)))
        self.assertEqual("你你你好", subset_font.read_dict_values(str(self.new)))

    def test_an_unknown_file_is_refused(self):
        self.old.write_bytes(b"something else entirely")
        with self.assertRaises(SystemExit):
            build_mode_tables.character_weights(self.old)


if __name__ == "__main__":
    unittest.main()
