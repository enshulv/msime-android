import io
import os
import subprocess
import sys
import tempfile
import unittest
from contextlib import redirect_stdout
from pathlib import Path
from unittest import mock

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import cases  # noqa: E402
import driver  # noqa: E402
import run  # noqa: E402
import upgrade  # noqa: E402


def adb_returns(code, stdout=b"", stderr=b""):
    return mock.patch.object(driver.subprocess, "run",
                             lambda command, **_: subprocess.CompletedProcess(command, code, stdout, stderr))


LOST = [
    "error: device offline",
    "error: device 'emulator-5580' not found",
    "adb: device 'emulator-5580' not found",
    "error: device not found",
    "adb: no devices/emulators found",
    "error: closed",
    "adb: error: connect failed: closed",
    "error: device unauthorized.",
    "error: device still authorizing",
    "error: protocol fault (couldn't read status): Connection reset by peer",
    "adb: unable to connect for unroot: closed",
    "* daemon not running; starting now at tcp:5037\nadb: cannot connect to daemon",
]

NOT_LOST = [
    (1, b"", b""),
    (127, b"", b"/system/bin/sh: pidof: not found\n"),
    (1, b"", b"cat: files/x: No such file or directory\n"),
    (1, b"", b"run-as: package not debuggable: app.msime.android.dev\n"),
    (1, b"error: device offline\n", b""),
    (255, b"", b"Error: Activity class does not exist.\n"),
    (1, b"", b"error: closed source file\n"),
]


class TellingALostDeviceFromAFailedCommand(unittest.TestCase):
    def test_what_adb_says_when_it_cannot_reach_the_device_raises_whether_or_not_checked(self):
        for message in LOST:
            for check in (True, False):
                with self.subTest(message=message, check=check), adb_returns(1, stderr=message.encode() + b"\r\n"):
                    with self.assertRaises(driver.Unreachable) as raised:
                        driver.Device("adb", None).shell("true", check=check)
                    self.assertIn("设备连不上", str(raised.exception))

    def test_a_command_that_merely_failed_on_the_device_is_not_a_lost_device(self):
        for code, stdout, stderr in NOT_LOST:
            with self.subTest(stderr=stderr, stdout=stdout), adb_returns(code, stdout, stderr):
                self.assertEqual(stdout.decode(), driver.Device("adb", None).shell("x", check=False))

    def test_a_command_that_succeeded_is_not_a_lost_device_whatever_it_printed(self):
        with adb_returns(0, b"ok", b"error: device offline\n"):
            self.assertEqual("ok", driver.Device("adb", None).shell("x"))

    def test_becoming_root_rides_out_the_drop_it_causes(self):
        replies = [(0, b"2000\n", b""), (0, b"restarting adbd as root\n", b""), (1, b"", b"error: closed\n"),
                   (1, b"", b"error: closed\n"), (0, b"restarting\n", b""), (0, b"", b""), (0, b"0\n", b"")]
        def fake(command, **_):
            return subprocess.CompletedProcess(command, *replies.pop(0))
        with mock.patch.object(driver.subprocess, "run", fake), mock.patch.object(driver.time, "sleep", lambda s: None):
            self.assertTrue(driver.Device("adb", None).become_root())

    def test_waiting_for_the_restart_into_chinese_rides_out_a_drop(self):
        boots = [driver.Unreachable("设备连不上"), "1"]
        class Restarting:
            def become_root(self):
                return True

            def shell(self, command, **_):
                if "boot_completed" in command and command.startswith("getprop"):
                    value = boots.pop(0)
                    if isinstance(value, Exception):
                        raise value
                    return value
                return ""
        with mock.patch.object(driver.time, "sleep", lambda s: None):
            driver.use_chinese(Restarting())
        self.assertEqual([], boots)

    def test_the_upgrade_check_reads_the_device_the_same_way(self):
        with adb_returns(1, stderr=b"error: device offline\n"), tempfile.TemporaryDirectory() as directory, \
                mock.patch.dict(os.environ, {"E2E_OWNED_SERIAL": "emulator-5580"}), \
                mock.patch.object(driver.time, "sleep", lambda s: None), redirect_stdout(io.StringIO()) as out:
            code = upgrade.main(["--package", driver.PACKAGE, "--out", directory, "--new", "new.apk",
                                 "-s", "emulator-5580"])
        self.assertEqual(1, code)
        self.assertIn("设备连不上", out.getvalue())


class Phone:
    def __init__(self, **replies):
        self.replies = replies

    def answer(self, command, check):
        for needle, reply in self.replies.items():
            if needle.replace("dumpsys_", "dumpsys ") in command:
                code, stdout = reply
                if check and code:
                    raise RuntimeError(f"adb {command}: failed")
                return stdout
        return ""

    def shell(self, command, data=None, check=True):
        return self.answer(command, check)

    def run_as(self, command, data=None, check=True):
        return self.answer(command, check)

    def adb(self, *args, check=True, **_):
        return self.answer(" ".join(args), check).encode()


def session(phone):
    return driver.Session(phone, Path("."), {})


class NothingPassesOnAnUnreadRead(unittest.TestCase):
    def setUp(self):
        patch = mock.patch.object(driver.time, "sleep", lambda s: None)
        patch.start()
        self.addCleanup(patch.stop)

    def test_an_unreadable_crash_buffer_is_not_no_crash(self):
        with self.assertRaises(RuntimeError):
            session(Phone(crash=(1, ""))).crashes()
        self.assertEqual("", session(Phone(crash=(0, ""))).crashes())

    def test_an_unreadable_or_empty_events_buffer_is_not_no_anr(self):
        for reply in ((1, ""), (0, "")):
            with self.subTest(reply=reply), self.assertRaises(RuntimeError):
                session(Phone(events=reply)).anrs()
        self.assertEqual([], session(Phone(events=(0, "I am_create_activity: x\n"))).anrs())

    def test_preferences_that_cannot_be_read_do_not_count_as_a_key_being_absent(self):
        with mock.patch.object(driver, "PREF_TIMEOUT", 0):
            for reply in ((0, ""), (0, "<map><string name='a'>"), (1, "")):
                with self.subTest(reply=reply), self.assertRaises((driver.Failure, RuntimeError)):
                    session(Phone(shared_prefs=reply)).expect_pref("emoji", lambda v: not v, "stays empty")

    def test_a_missing_file_or_key_is_absent(self):
        for stdout in (driver.NO_FILE + "\n", "<map />"):
            with self.subTest(stdout=stdout):
                session(Phone(shared_prefs=(0, stdout))).expect_pref("emoji", lambda v: not v, "stays empty")

    def test_preferences_caught_half_written_are_read_again(self):
        replies = ["<map><str", "<map><string name='a'>b</string></map>"]
        class Writing(Phone):
            def run_as(self, command, data=None, check=True):
                return replies.pop(0)
        session(Writing()).expect_pref("a", lambda v: v == "b", "b")

    def test_a_process_that_could_not_be_found_cannot_be_seen_to_die(self):
        with self.assertRaises(driver.Failure) as raised:
            session(Phone(pidof=(1, ""))).kill_ime()
        self.assertIn("input method process", raised.exception.what)

    def test_no_vibrator_history_is_not_a_history_without_the_app(self):
        with self.assertRaises(RuntimeError):
            session(Phone(dumpsys_vibrator=(1, ""))).note_vibrations()
        with self.assertRaises(RuntimeError):
            session(Phone(dumpsys_vibrator=(0, ""))).note_vibrations()


class Quiet:
    soft_keyboard = True

    def run_case(self, **broken):
        def raise_(error):
            def read(self):
                raise error
            return read
        methods = {"reset": lambda self, keep=False: None, "open": lambda self, field: None,
                   "shot": lambda self, name: None, "crashes": lambda self: "", "anrs": lambda self: [],
                   "full_log": lambda self: "", "put_soft_keyboard": lambda self, shown: None}
        methods.update({name: raise_(error) for name, error in broken.items() if name != "put_soft_keyboard"})
        if "put_soft_keyboard" in broken:
            def put(self, shown):
                raise broken["put_soft_keyboard"]
            methods["put_soft_keyboard"] = put
        with tempfile.TemporaryDirectory() as directory, mock.patch.multiple(driver.Session, **methods):
            return run.run_case(None, cases.case("one", soft_keyboard=self.soft_keyboard), Path(directory))


class AfterTheSteps(unittest.TestCase):
    def test_an_events_buffer_that_cannot_be_read_fails_a_passing_case(self):
        result = Quiet().run_case(anrs=RuntimeError("events buffer is empty"))
        self.assertEqual("ERROR", result["status"])

    def test_losing_the_device_while_reading_crashes_is_reported_as_that(self):
        result = Quiet().run_case(crashes=driver.Unreachable("设备连不上"))
        self.assertEqual(("ERROR", "设备连不上"), (result["status"], result["step"]))

    def test_losing_the_device_while_restoring_the_keyboard_does_not_abort_the_run(self):
        quiet = Quiet()
        quiet.soft_keyboard = False
        result = quiet.run_case(put_soft_keyboard=driver.Unreachable("设备连不上"))
        self.assertEqual(("ERROR", "设备连不上"), (result["status"], result["step"]))


if __name__ == "__main__":
    unittest.main()
