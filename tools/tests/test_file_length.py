import os
import unittest

from support import JAVA, RepoTest, run_checks

LONG = JAVA + "keyboard/KeyboardView.kt"


def lines(count):
    return "".join("val line%d = %d\n" % (i, i) for i in range(count))


class FileLengthTest(RepoTest):
    def hints(self, base="base"):
        report = run_checks(self.root, base=base)
        self.assertEqual([], [str(f) for f in report.findings if f.rule == "file-length"])
        return [note for note in report.notes if "超过 700 行" in note]

    def start(self, count, path=LONG):
        self.write(path, lines(count))
        self.commit_base()

    def test_a_long_file_that_grew_is_named_without_failing(self):
        self.start(720)
        self.write(LONG, lines(721))
        hints = self.hints()
        self.assertEqual(1, len(hints))
        self.assertIn(LONG, hints[0])
        self.assertIn("720", hints[0])
        self.assertIn("721", hints[0])

    def test_crossing_the_line_is_named(self):
        self.start(700)
        self.write(LONG, lines(701))
        self.assertEqual(1, len(self.hints()))

    def test_a_new_long_file_is_named(self):
        self.commit_base()
        self.write("engine/src/query/long.cpp", lines(701))
        self.assertEqual(1, len(self.hints()))

    def test_a_file_at_the_line_says_nothing(self):
        self.start(699)
        self.write(LONG, lines(700))
        self.assertEqual([], self.hints())

    def test_a_long_file_that_did_not_grow_says_nothing(self):
        self.start(720)
        for count in (720, 710):
            with self.subTest(count):
                self.write(LONG, lines(count).replace("line0 ", "first "))
                self.assertEqual([], self.hints())

    def test_a_renamed_file_is_compared_with_what_it_was(self):
        self.start(720)
        os.rename(os.path.join(self.root, LONG), os.path.join(self.root, JAVA + "keyboard/Keys.kt"))
        self.git("add", "-A")
        self.assertEqual([], self.hints())

    def test_generated_files_data_and_documents_are_not_source_files(self):
        self.commit_base()
        for path in (JAVA + "settings/SettingKeys.kt", "engine/src/syllable_data.inc", "docs/long.md"):
            self.write(path, lines(800))
        self.assertEqual([], self.hints())

    def test_the_input_service_and_the_session_are_named_earlier(self):
        paths = (JAVA + "core/MsimeInputService.kt", JAVA + "ime/MsimeInputService.kt", "engine/src/session.cpp",
                 "engine/src/session/keys.cpp")
        self.commit_base()
        for path in paths:
            self.write(path, lines(401))
        report = run_checks(self.root, base="base")
        self.assertEqual([], [str(f) for f in report.findings if f.rule == "file-length"])
        named = [note for note in report.notes if "超过 400 行" in note]
        for path in paths:
            self.assertTrue(any(note.startswith(path) for note in named), (path, report.notes))

    def test_the_input_service_at_its_line_says_nothing(self):
        self.commit_base()
        self.write(JAVA + "core/MsimeInputService.kt", lines(400))
        self.assertEqual([], [note for note in run_checks(self.root, base="base").notes if "超过" in note and "行" in note])

    def test_without_a_base_there_is_nothing_to_compare(self):
        self.write(LONG, lines(800))
        self.assertEqual([], self.hints(base=None))


if __name__ == "__main__":
    unittest.main()
