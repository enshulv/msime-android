import unittest

from support import RepoTest

OWNER = "data/custom/SchemeFiles.kt"
NAMED = 'val directory = java.io.File("helpcode/custom")'
JOINED = (
    'val directory = java.io.File("$filesDir/helpcode/custom")',
    'val directory = java.io.File(filesDir, "/helpcode/custom/a.txt")',
    'val directory = java.io.File(java.io.File(filesDir, "helpcode"), "custom")',
    'val directory = filesDir.resolve("helpcode").resolve("custom")',
    'val directory = java.io.File(filesDir, BackupPaths.HELPCODE)',
)
UNRELATED = (
    'val key = "helpcode/customize"',
    'val key = File(filesDir, "helpcode")',
    '// "helpcode/custom" 由码表库读写',
)


class TestSingleWriter(RepoTest):
    def test_another_file_naming_the_directory_is_blocked(self):
        self.kotlin("home/PackHelpcode.kt", NAMED)
        self.assertBlocked("single-writer", "helpcode/custom")

    def test_the_directory_put_together_on_one_line_or_taken_from_the_backup_table_is_blocked(self):
        for line in JOINED:
            with self.subTest(line):
                self.kotlin("home/PackHelpcode.kt", line)
                self.assertBlocked("single-writer", "helpcode/custom")

    def test_names_that_only_look_alike_are_left_alone(self):
        for line in UNRELATED:
            with self.subTest(line):
                self.kotlin("home/PackHelpcode.kt", line)
                self.assertEqual(self.findings("single-writer"), [])

    def test_the_owner_may_name_it(self):
        self.kotlin(OWNER, NAMED)
        self.assertEqual(self.findings("single-writer"), [])

    def test_the_backup_may_restore_through_its_path_table(self):
        self.kotlin("data/backup/BackupRepository.kt", "val directory = BackupPaths.HELPCODE")
        self.assertEqual(self.findings("single-writer"), [])

    def test_the_backup_does_not_spell_the_directory_itself(self):
        self.kotlin("data/backup/BackupRepository.kt", NAMED)
        self.assertBlocked("single-writer", "helpcode/custom")


if __name__ == "__main__":
    unittest.main()
