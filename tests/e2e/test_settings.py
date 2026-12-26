import os
import sys
import tempfile
import tomllib
import unittest
from pathlib import Path
from unittest import mock

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import cases  # noqa: E402
import cases_upgrade_seed  # noqa: E402
import driver  # noqa: E402
import run  # noqa: E402

CONTRACTS = Path(__file__).resolve().parents[2] / "contracts" / "settings"

SCREEN = """<?xml version='1.0' ?><hierarchy>
<node package="{package}" class="android.widget.CompoundButton" bounds="[0,100][200,200]" />
<node package="{package}" class="android.widget.Switch" bounds="[900,900][1000,1000]" />
<node package="{package}" class="android.widget.Switch" bounds="[900,300][1000,400]" />
<node package="com.android.systemui" class="android.widget.Switch" bounds="[900,0][1000,50]" />
</hierarchy>"""


class Phone:
    def __init__(self, stored="false", shown=".settings.SettingsActivity"):
        self.commands, self.stored, self.shown = [], stored, shown

    def shell(self, command, data=None, check=True):
        self.commands.append(command)
        if "topResumedActivity" in command:
            return f"topResumedActivity=x/{self.shown}"
        if command.startswith("uiautomator"):
            return SCREEN.format(package=driver.PACKAGE)
        return ""

    def run_as(self, command, data=None, check=True):
        return f"<map><boolean name='clipboard_enabled' value='{self.stored}' /></map>"

    def adb(self, *args, **_):
        self.commands.append(" ".join(args))
        return b""

    def become_root(self):
        self.commands.append("become root")
        return True


class Switching(Phone):
    def __init__(self, on, key):
        super().__init__()
        self.on, self.key, self.stored_once = on, key, False

    def adb(self, *args, **_):
        if "tap" in args:
            self.on, self.stored_once = not self.on, True
        return super().adb(*args)

    def shell(self, command, data=None, check=True):
        if command.startswith("input tap"):
            self.on, self.stored_once = not self.on, True
        return super().shell(command, data, check)

    def run_as(self, command, data=None, check=True):
        if not self.stored_once:
            return "<map />"
        return f"<map><boolean name='{self.key}' value='{str(self.on).lower()}' /></map>"


class SettingsPage(unittest.TestCase):
    def test_a_switch_ends_up_on_whether_the_app_shipped_it_on_or_off(self):
        for shipped_on, key in ((True, "clipboard_enabled"), (False, "utility.clipboard_history")):
            phone = Switching(shipped_on, key)
            with tempfile.TemporaryDirectory() as directory, \
                    mock.patch.object(driver.time, "sleep", lambda s: None), \
                    mock.patch.object(driver, "TIMEOUT", 0):
                driver.Session(phone, Path(directory), {}).choose_switch(
                    "DATA", "utility.clipboard_history", ("utility.clipboard_history", "clipboard_enabled"), "true")
            self.assertTrue(phone.on, key)

    def toggle(self, phone):
        with tempfile.TemporaryDirectory() as directory, \
                mock.patch.object(driver.time, "sleep", lambda s: None), \
                mock.patch.object(driver, "TIMEOUT", 0):
            driver.Session(phone, Path(directory), {}).toggle_setting(
                "DATA", "utility.clipboard_history", "clipboard_enabled", "false")
        return phone.commands

    def test_the_page_is_opened_at_the_setting_as_root_which_is_then_kept(self):
        commands = self.toggle(Phone())
        start = next(i for i, c in enumerate(commands) if c.startswith("am start"))
        self.assertIn(".settings.SettingsActivity", commands[start])
        self.assertIn("--es page DATA --es anchor utility.clipboard_history", commands[start])
        self.assertLess(commands.index("become root"), start)
        self.assertNotIn("unroot", commands)

    def test_the_highest_switch_of_the_app_is_the_one_tapped(self):
        self.assertEqual(["input tap 950 350"], [c for c in self.toggle(Phone()) if c.startswith("input tap")])

    def test_a_tap_that_stored_nothing_fails(self):
        with self.assertRaises(driver.Failure) as raised:
            self.toggle(Phone(stored="true"))
        self.assertIn("clipboard_enabled", raised.exception.what)

    def test_a_page_that_did_not_open_fails_before_anything_is_tapped(self):
        phone = Phone(shown=".e2e.E2eActivity")
        with self.assertRaises(driver.Failure):
            self.toggle(phone)
        self.assertFalse([c for c in phone.commands if c.startswith("input tap")])


class Adbd:
    def __init__(self, *uids, refuses=False):
        self.uids, self.refuses, self.commands = list(uids), refuses, []

    def __call__(self, *args):
        self.commands.append(" ".join(args))
        if args == ("root",):
            return "adbd cannot run as root in production builds" if self.refuses else "restarting adbd as root"
        if args == ("shell", "id", "-u"):
            uid = self.uids.pop(0) if len(self.uids) > 1 else self.uids[0]
            if uid is None:
                raise RuntimeError("adb: unable to connect for root: closed")
            return uid + "\n"
        return ""


class BecomingRoot(unittest.TestCase):
    def become_root(self, adbd):
        with mock.patch.object(driver.time, "sleep", lambda s: None):
            return driver.become_root(adbd)

    def test_a_device_that_is_root_already_is_not_restarted(self):
        adbd = Adbd("0")
        self.assertTrue(self.become_root(adbd))
        self.assertNotIn("root", adbd.commands)

    def test_it_is_done_only_once_the_device_answers_as_root(self):
        adbd = Adbd("2000", None, None, "0")
        self.assertTrue(self.become_root(adbd))
        self.assertEqual("shell id -u", adbd.commands[-1])

    def test_a_device_that_never_answers_again_is_unreachable_after_a_bounded_number_of_tries(self):
        adbd = Adbd(None)
        with self.assertRaises(driver.Unreachable) as raised:
            self.become_root(adbd)
        self.assertIn("设备连不上", str(raised.exception))
        self.assertEqual(driver.ROOT_ATTEMPTS, adbd.commands.count("root"))

    def test_a_build_that_cannot_be_root_says_so_without_retrying(self):
        adbd = Adbd("2000", refuses=True)
        self.assertFalse(self.become_root(adbd))
        self.assertEqual(1, adbd.commands.count("root"))

    def test_setting_the_language_does_not_give_root_back(self):
        phone = Phone()
        phone.shell = lambda command, **_: "1" if "boot_completed" in command else ""
        with mock.patch.object(driver.time, "sleep", lambda s: None):
            driver.use_chinese(phone)
        self.assertIn("become root", phone.commands)
        self.assertNotIn("unroot", phone.commands)

    def test_a_lost_device_is_not_reported_as_a_failing_case(self):
        def lost(session):
            raise driver.Unreachable("设备连不上")
        with tempfile.TemporaryDirectory() as directory, \
                mock.patch.object(driver.Session, "reset", lambda self, keep=False: None), \
                mock.patch.object(driver.Session, "open", lambda self, field: None), \
                mock.patch.object(driver.Session, "shot", lambda self, name: None), \
                mock.patch.object(driver.Session, "crashes", lambda self: ""), \
                mock.patch.object(driver.Session, "anrs", lambda self: []), \
                mock.patch.object(driver.Session, "full_log", lambda self: ""):
            result = run.run_case(None, cases.case("one", ("call", lost)), Path(directory))
        self.assertEqual(("ERROR", "设备连不上"), (result["status"], result["step"]))


def declared():
    settings = {}
    for path in CONTRACTS.glob("*.toml"):
        for entry in tomllib.loads(path.read_text(encoding="utf-8")).get("setting", []):
            settings[entry["key"]] = entry
    return settings


class CasesNameDeclaredSettings(unittest.TestCase):
    def test_every_switch_a_case_flips_exists_on_that_page_under_that_name(self):
        steps = [step for case in cases.CASES + cases_upgrade_seed.CASES for step in case["steps"]
                 if step[0] == "toggle_setting"]
        self.assertTrue(steps)
        settings = declared()
        for _, page, key, storage, wanted in steps:
            entry = settings[key]
            self.assertEqual((page.lower(), storage, "bool"), (entry["page"], entry["storage"], entry["type"]), key)

    def test_the_upgrade_seed_flips_several_settings_away_from_their_default(self):
        chosen = {step[2]: step[-1] for case in cases_upgrade_seed.CASES for step in case["steps"]
                  if step[0] in ("toggle_setting", "choose_switch", "choose_option")}
        self.assertGreaterEqual(len(chosen), 4)
        settings = declared()
        for key, wanted in chosen.items():
            self.assertNotEqual(str(settings[key]["default"]).lower(), wanted, key)

    def test_the_upgrade_seed_reads_both_the_old_and_the_new_storage_key(self):
        settings = declared()
        steps = [step for case in cases_upgrade_seed.CASES for step in case["steps"]
                 if step[0] in ("choose_switch", "choose_option")]
        self.assertTrue(steps)
        for step in steps:
            entry = settings[step[2]]
            self.assertEqual({entry["storage"], entry["migrated_from"]}, set(step[3]), step[2])
            self.assertEqual(step[1].lower(), entry["page"], step[2])
        for step in steps:
            if step[0] == "choose_option":
                entry = settings[step[2]]
                self.assertEqual(entry["title"], step[4])
                self.assertEqual(entry["labels"][entry["values"].index(step[6])], step[5][-1])


if __name__ == "__main__":
    unittest.main()
