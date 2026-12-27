import os
import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import driver  # noqa: E402
import upgrade  # noqa: E402

SETTINGS = "<map><string name='a'>b</string></map>"


class Home:
    def __init__(self, test):
        folder = tempfile.TemporaryDirectory()
        test.addCleanup(folder.cleanup)
        self.root = Path(folder.name)
        (self.root / "shared_prefs").mkdir()
        (self.root / "files" / "userdata").mkdir(parents=True)
        self.after = []

    def put(self, path, content):
        (self.root / path).write_text(content, encoding="utf-8", newline="\n")

    def run(self, command):
        done = subprocess.run([shutil.which("sh"), "-c", command], cwd=self.root, capture_output=True)
        if self.after:
            self.after.pop(0)()
        if done.returncode:
            raise RuntimeError(done.stderr.decode(errors="replace"))
        return done.stdout.decode()


def session(home):
    class Device:
        def run_as(self, command, data=None, check=True):
            return home.run(command)

    return driver.Session(Device(), Path("."), {})


class SettingsReadWhileTheyAreWritten(unittest.TestCase):
    def test_an_empty_file_is_read_again_until_it_is_written(self):
        home = Home(self)
        home.put("shared_prefs/msime_settings.xml", "")
        home.after = [lambda: home.put("shared_prefs/msime_settings.xml", SETTINGS)]

        self.assertEqual({"a": "b"}, session(home).stored_prefs())

    def test_with_only_the_backup_the_new_file_is_waited_for(self):
        home = Home(self)
        home.put("shared_prefs/msime_settings.xml.bak", "<map />")

        def finish():
            home.put("shared_prefs/msime_settings.xml", SETTINGS)
            (home.root / "shared_prefs/msime_settings.xml.bak").unlink()

        home.after = [finish]

        self.assertEqual({"a": "b"}, session(home).stored_prefs())

    def test_a_file_that_never_becomes_readable_fails_and_names_what_is_there(self):
        home = Home(self)
        home.put("shared_prefs/msime_settings.xml.bak", SETTINGS)

        with mock.patch.object(driver, "PREF_TIMEOUT", 0.3), self.assertRaises(driver.Failure) as raised:
            session(home).stored_prefs()

        self.assertIn("msime_settings.xml.bak", raised.exception.actual)


class UserDataReadWhileItIsMerged(unittest.TestCase):
    def test_a_journal_rotated_during_the_read_is_read_again(self):
        home = Home(self)
        home.put("files/userdata/journal.tsv", "H\tjournal\n")
        userdata = home.root / "files" / "userdata"
        home.after = [lambda: (userdata / "journal.tsv").rename(userdata / "journal.prev.tsv")]

        read = upgrade.read_userdata(home.run)

        self.assertEqual({"journal.prev.tsv": ["H\tjournal", ""]}, read)

    def test_an_install_without_user_data_has_none(self):
        home = Home(self)
        (home.root / "files" / "userdata").rmdir()

        self.assertEqual({}, upgrade.read_userdata(home.run))


if __name__ == "__main__":
    unittest.main()
