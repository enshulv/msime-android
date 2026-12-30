# SPDX-License-Identifier: GPL-3.0-only
# SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

import helpcode

SOURCE = """#,万象,自然码,首右
一,一一 aa,一一aa,一一 hh
得,彳寸 rc,彳寸xc｜彳寸rc｜日寸rc,丿日 pl
敱,x,.pd｜.ud,y
无,x,,y
短,x
一,x,二zz,y
两字,x,aa,y
"""


class HelpcodeTableTest(unittest.TestCase):
    def test_every_code_of_the_column_is_kept_once_in_order(self):
        lines = helpcode.table(SOURCE, "ziranma", frozenset("一得敱无短")).splitlines()
        self.assertEqual(["一=aa", "得=xc|rc", "敱=pd|ud"], [line for line in lines if not line.startswith("#")])
        self.assertIn("CC BY 4.0", lines[0])
        self.assertIn("作过修改", lines[1])

    def test_a_character_outside_the_kept_set_is_left_out(self):
        lines = helpcode.table(SOURCE, "ziranma", frozenset("得")).splitlines()
        self.assertEqual(["得=xc|rc"], [line for line in lines if not line.startswith("#")])

    def test_each_table_keeps_a_recorded_set_of_single_characters(self):
        for name in helpcode.TABLES:
            with self.subTest(name=name):
                kept = helpcode.characters(name)
                self.assertGreater(len(kept), 8000)
                self.assertEqual({1}, {len(character) for character in kept})


if __name__ == "__main__":
    unittest.main()
