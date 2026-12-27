import io
import os
import struct
import sys
import tempfile
import unittest
from contextlib import redirect_stderr, redirect_stdout
from pathlib import Path
from unittest import mock

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import check_position  # noqa: E402
import device_checks  # noqa: E402
import device_probe  # noqa: E402
import driver  # noqa: E402

DUMP = """  Window #3 Window{1a2b u0 StatusBar}:
    mHasSurface=true
  Window #4 Window{3c4d u0 InputMethod}:
    mGivenContentInsets=[0,1200] mGivenVisibleInsets=[0,1200]
    Requested w=1080 h=2337
    display=[0,0][1080,2400]
    mFrame=[0,63][1080,2400] last=[0,0][0,0]
    mHasSurface=true
  Window #5 Window{5e6f u0 Wallpaper}:
    mGivenContentInsets=[0,1]
"""

SEEN = {"keyboard_top": 1263, "app_keyboard_height": 1137, "editor_bottom": 1200, "text": "a"}


class FakeDevice:
    def __init__(self):
        self.commands = []

    def shell(self, command, data=None, check=True):
        self.commands.append(command)
        if command == "cmd uimode night":
            return "Night mode: yes\n"
        if command.startswith("settings get system user_rotation"):
            return "1\n"
        if command.startswith("settings get secure default_input_method"):
            return "other/.Keyboard\n"
        if command.startswith("settings get"):
            return "null\n"
        if command == "ime list -s":
            return "other/.Keyboard\nthird/.Keyboard\n"
        return ""


class WindowTest(unittest.TestCase):
    def test_reads_the_input_method_window_only(self):
        self.assertEqual(device_probe.parse_ime_window(DUMP),
                         {"visible": True, "short": True, "frame": [0, 63, 1080, 2400], "top": 1263})

    def test_window_as_tall_as_the_display_is_not_short(self):
        self.assertFalse(device_probe.parse_ime_window(DUMP.replace("h=2337", "h=2400"))["short"])

    def test_no_input_method_window(self):
        self.assertEqual(device_probe.parse_ime_window("  Window #1 Window{1 u0 StatusBar}:\n"), {})


class CriteriaTest(unittest.TestCase):
    def test_same_keyboard_has_not_moved(self):
        self.assertEqual(device_probe.moved(SEEN, dict(SEEN)), [])

    def test_a_moved_keyboard_and_another_height_are_both_named(self):
        now = dict(SEEN, keyboard_top=1017, app_keyboard_height=1383)
        self.assertEqual(len(device_probe.moved(SEEN, now)), 2)

    def test_the_editor_is_compared_only_with_the_same_text(self):
        self.assertEqual(len(device_probe.moved(SEEN, dict(SEEN, editor_bottom=1100))), 1)
        self.assertEqual(device_probe.moved(SEEN, dict(SEEN, editor_bottom=1100, text="a\n")), [])

    def test_covered_editor(self):
        self.assertEqual(device_probe.covered(SEEN), [])
        self.assertEqual(len(device_probe.covered(dict(SEEN, editor_bottom=1300))), 1)
        self.assertEqual(len(device_probe.covered(dict(SEEN, keyboard_top=None))), 1)


class PositionTest(unittest.TestCase):
    def screen(self, keyboard_rows):
        width, height = 8, 100
        pixels = bytearray(width * height * 4)
        for y in keyboard_rows:
            pixels[(y * width + width - 3) * 4] = 255
        return struct.pack("<III", width, height, 1) + bytes(pixels)

    def test_rows_that_differ_below_the_status_bar(self):
        baseline = check_position.column(self.screen([]))
        now = check_position.column(self.screen([2, 60, 99]))
        self.assertEqual(check_position.changed_rows(baseline, now, 10), (60, 99))
        self.assertIsNone(check_position.changed_rows(baseline, baseline, 10))

    def test_keyboard_has_to_reach_the_bottom(self):
        self.assertEqual(check_position.off_bottom((60, 99), 100, 5), [])
        self.assertEqual(len(check_position.off_bottom((30, 70), 100, 5)), 1)
        self.assertEqual(len(check_position.off_bottom(None, 100, 5)), 1)


class EntryTest(unittest.TestCase):
    def test_all_checks_by_default_or_the_named_ones(self):
        self.assertEqual(device_checks.arguments([]).checks, ["panels", "height", "position", "rotation"])
        self.assertEqual(device_checks.arguments(["--check", "rotation,panels"]).checks, ["rotation", "panels"])

    def test_refuses_an_unknown_check_and_a_connected_run_without_serial(self):
        saved = os.environ.pop("ANDROID_SERIAL", None)
        try:
            for argv in (["--check", "voice"], ["--connected"], ["--rounds", "0"]):
                with redirect_stderr(io.StringIO()), self.assertRaises(SystemExit):
                    device_checks.arguments(argv)
        finally:
            if saved is not None:
                os.environ["ANDROID_SERIAL"] = saved

    def test_any_failure_or_nothing_passed_is_a_nonzero_exit(self):
        passed = {"name": "a", "status": "PASS"}
        skipped = {"name": "b", "status": "SKIP"}
        self.assertEqual(device_checks.summary([passed, skipped])[1], 0)
        self.assertEqual(device_checks.summary([passed, {"name": "c", "status": "FAIL"}])[1], 1)
        self.assertEqual(device_checks.summary([skipped])[1], 1)


class StepTest(unittest.TestCase):
    def test_a_step_fails_on_a_collected_problem_or_an_exception_and_can_be_skipped(self):
        def broken():
            probe.expect("here", ["moved"])

        def raising():
            raise AssertionError("gone")

        def skipping():
            raise device_probe.Skip("not on this image")

        with tempfile.TemporaryDirectory() as out, redirect_stdout(io.StringIO()), redirect_stderr(io.StringIO()):
            probe = device_probe.Probe(FakeDevice(), Path(out), 1)
            results = [probe.step("ok", lambda: None), probe.step("broken", broken),
                       probe.step("raising", raising), probe.step("skipping", skipping)]
        self.assertEqual(results, [True, False, False, False])
        self.assertEqual([r["status"] for r in probe.records], ["PASS", "FAIL", "FAIL", "SKIP"])
        self.assertIn("here: moved", probe.records[1]["error"])


class InstallTest(unittest.TestCase):
    def test_waits_after_installing_before_anything_else_runs(self):
        order = []
        device = mock.Mock()
        device.adb.side_effect = lambda *args, **kwargs: order.append(args)
        with mock.patch.object(driver.time, "sleep", side_effect=order.append):
            driver.install(device, "-r", "app.apk")
        self.assertEqual(order, [("install", "-r", "app.apk"), driver.REBIND_SECONDS])


class RestoreTest(unittest.TestCase):
    def test_puts_back_what_was_there(self):
        device = FakeDevice()
        saved = device_probe.save_device(device)
        device.commands.clear()
        device_probe.restore_device(device, saved)
        self.assertIn("cmd uimode night yes", device.commands)
        self.assertIn("ime enable third/.Keyboard", device.commands)
        self.assertIn("ime enable other/.Keyboard; ime set other/.Keyboard", device.commands)
        self.assertIn("settings put system user_rotation 1", device.commands)
        self.assertIn("settings delete global window_animation_scale", device.commands)


if __name__ == "__main__":
    unittest.main()
