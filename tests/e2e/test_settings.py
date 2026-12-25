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


class SettingsPage(unittest.TestCase):
    def toggle(self, phone):
        with tempfile.TemporaryDirectory() as directory, \
                mock.patch.object(driver.time, "sleep", lambda s: None), \
                mock.patch.object(driver, "TIMEOUT", 0):
            driver.Session(phone, Path(directory), {}).toggle_setting(
                "DATA", "utility.clipboard_history", "clipboard_enabled", "false")
        return phone.commands

    def test_the_page_is_opened_at_the_setting_as_root_and_root_is_given_back(self):
        commands = self.toggle(Phone())
        start = next(i for i, c in enumerate(commands) if c.startswith("am start"))
        self.assertIn(".settings.SettingsActivity", commands[start])
        self.assertIn("--es page DATA --es anchor utility.clipboard_history", commands[start])
        self.assertLess(commands.index("root"), start)
        self.assertLess(start, commands.index("unroot"))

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
        flipped = {step[2]: step[4] for case in cases_upgrade_seed.CASES for step in case["steps"]
                   if step[0] == "toggle_setting"}
        self.assertGreaterEqual(len(flipped), 3)
        settings = declared()
        for key, wanted in flipped.items():
            self.assertNotEqual(str(settings[key]["default"]).lower(), wanted, key)


if __name__ == "__main__":
    unittest.main()
