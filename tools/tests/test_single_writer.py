import unittest

from support import RepoTest

OWNER = "data/custom/SchemeFiles.kt"
NAMED = 'val directory = java.io.File("helpcode/custom")'


class TestSingleWriter(RepoTest):
    def test_another_file_naming_the_directory_is_blocked(self):
        self.kotlin("home/PackHelpcode.kt", NAMED)
        self.assertBlocked("single-writer", "helpcode/custom")

    def test_the_owner_may_name_it(self):
        self.kotlin(OWNER, NAMED)
        self.assertEqual(self.findings("single-writer"), [])


if __name__ == "__main__":
    unittest.main()
