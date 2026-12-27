import os
import sys
import tempfile
import types
import unittest
from pathlib import Path
from unittest import mock

TOOLS = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, TOOLS)


def font_modules():
    names = ["fontTools", "fontTools.ttLib", "fontTools.varLib", "fontTools.subset", "fontTools.varLib.instancer"]
    modules = {name: types.ModuleType(name) for name in names}
    modules["fontTools.ttLib"].TTFont = None
    modules["fontTools.varLib"].instancer = modules["fontTools.varLib.instancer"]
    modules["fontTools"].subset = modules["fontTools.subset"]
    return modules


class CharactersOfTheBundledFont(unittest.TestCase):
    def test_the_character_decomposition_table_is_left_to_the_system_font(self):
        with mock.patch.dict(sys.modules, font_modules()):
            import subset_font

            with tempfile.TemporaryDirectory() as folder:
                tables = Path(folder) / "dict"
                tables.mkdir()
                (tables / "radical.tsv").write_text("\u34df\trare\n", encoding="utf-8")
                (tables / "symbols.tsv").write_text("\u34e4\tshown\n", encoding="utf-8")
                with mock.patch.object(subset_font, "ASSETS", folder), mock.patch.object(subset_font, "ROOT", folder):
                    characters = subset_font.collect()

        self.assertIn("\u34e4", characters)
        self.assertNotIn("\u34df", characters)


if __name__ == "__main__":
    unittest.main()
