import io
import os
import shlex
import struct
import sys
import tempfile
import unittest
from contextlib import redirect_stderr, redirect_stdout
from pathlib import Path
from unittest import mock

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import check_height  # noqa: E402
import check_panels  # noqa: E402
import check_position  # noqa: E402
import check_rotation  # noqa: E402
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
        if command == "settings get secure default_input_method":
            return "app.msime.android.dev/.Ime\n"
        if command.startswith("ime list"):
            return "app.msime.android.dev/.Ime\nother/.Keyboard\n"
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


class TapPointsTest(unittest.TestCase):
    STATE = {"density": 2.0, "editorTop": 1300, "contentTop": 100, "width": 1000}

    def test_taps_fall_between_the_status_bar_and_the_field(self):
        self.assertEqual(device_probe.tap_points(self.STATE, {"top": 1500}), [(500.0, 500.0), (500.0, 900.0)])

    def test_a_keyboard_above_the_field_bounds_the_taps(self):
        self.assertEqual(device_probe.tap_points(self.STATE, {"top": 700})[1], (500.0, 500.0))

    def test_no_tap_where_there_is_no_room(self):
        self.assertEqual(device_probe.tap_points(dict(self.STATE, editorTop=120), {}), [])

    def test_a_touchable_region_above_the_keyboard_is_a_problem(self):
        window = {"top": 457, "region": "SkRegion((128,457,2274,1080))"}
        self.assertEqual(device_probe.takes_touches_above_itself(window), [])
        window["region"] = "SkRegion((0,200,100,300)(0,457,2274,1080))"
        self.assertEqual(len(device_probe.takes_touches_above_itself(window)), 1)
        self.assertEqual(device_probe.takes_touches_above_itself({"top": 457}), [])


class FailureMessageTest(unittest.TestCase):
    def test_a_wait_that_ran_out_says_what_it_waited_for_and_what_was_there(self):
        probe = device_probe.Probe(FakeDevice(), Path("."), 1)
        probe.session = mock.Mock()
        probe.session.screen.return_value = {"top": "Recents", "texts": []}
        said = probe.explain(driver.Failure("toolbar button emoji", "condition reached", "timed out after 30s"))
        self.assertIn("waited for toolbar button emoji", said)
        self.assertIn("Recents", said)


class PannedPageTest(unittest.TestCase):
    def judged(self, editor_bottom, theirs):
        probe = mock.Mock()
        now = {"editor_bottom": editor_bottom, "keyboard_top": 1500}
        with mock.patch.object(check_height, "overlap_with_the_system_keyboard", return_value=("latin", theirs)):
            check_height.panned_like_the_system_keyboard(probe, now)
        return probe.expect.call_count

    def test_fails_only_when_more_is_hidden_than_behind_the_system_keyboard(self):
        self.assertEqual(self.judged(1500, 0), 0)
        self.assertEqual(self.judged(1535, 35), 0)
        self.assertEqual(self.judged(1536, 35), 1)


class SwitchKeyboardTest(unittest.TestCase):
    def run_step(self, system_keyboard, ours=lambda tapped: True):
        probe = mock.Mock(notes=[])
        probe.switch_to_other_keyboard.return_value = ("ours/.Ime", "other/.Keyboard")
        probe.other_keyboard_shown.side_effect = lambda package: system_keyboard(probe.tap_editor.call_count)

        def keyboard_up():
            if not ours(probe.tap_editor.call_count):
                raise driver.Failure("keyboard window", "condition reached", "timed out")

        probe.keyboard_up.side_effect = keyboard_up
        clock = iter(range(0, 10000, 5))
        with mock.patch.object(check_height, "seen"), mock.patch.object(check_height, "moved", return_value=[]), \
                mock.patch.object(check_height.time, "sleep"), \
                mock.patch.object(driver.time, "monotonic", side_effect=lambda: next(clock)):
            try:
                check_height.switch_keyboard(probe)
            finally:
                self.probe = probe

    def test_a_system_keyboard_that_shows_needs_no_tap(self):
        self.run_step(lambda taps: True)
        self.assertEqual((self.probe.notes, self.probe.tap_editor.call_count), ([], 0))

    def test_a_system_keyboard_that_shows_after_one_tap_is_noted(self):
        self.run_step(lambda taps: taps == 1)
        self.assertEqual(self.probe.notes, ["the system keyboard needed a tap on the field 1 time"])
        self.probe.switch_back.assert_called_once()

    def test_a_system_keyboard_that_stays_away_after_the_tap_fails(self):
        with self.assertRaises(driver.Failure):
            self.run_step(lambda taps: False)
        self.assertEqual(self.probe.tap_editor.call_count, 1)
        self.probe.switch_back.assert_called_once()

    def test_our_keyboard_needing_a_tap_after_switching_back_fails(self):
        with self.assertRaises(driver.Failure):
            self.run_step(lambda taps: True, ours=lambda taps: taps > 0)
        self.probe.tap_editor.assert_not_called()


class SwitchAtOnceTest(unittest.TestCase):
    def test_counts_the_taps_that_brought_the_keyboard_back(self):
        probe = mock.Mock(rounds=3, notes=[])
        probe.switch_to_other_keyboard.return_value = ("a", "b")
        with mock.patch.object(check_height, "seen"), mock.patch.object(check_height, "moved", return_value=[]), \
                mock.patch.object(check_height.time, "sleep"), \
                mock.patch.object(check_height, "shown", side_effect=[False, True, True, False, True]):
            result = check_height.switch_keyboard_at_once(probe)
        self.assertEqual(result, "needed a tap on the field 2 of 3")
        self.assertEqual(probe.notes, [result])
        self.assertEqual(probe.tap_editor.call_count, 2)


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


class ConnectedTest(unittest.TestCase):
    def run_main(self, *argv):
        out = io.StringIO()
        with mock.patch.object(sys, "argv", ["device_checks.py", *argv]), redirect_stdout(out):
            code = device_checks.main()
        return code, out.getvalue()

    def test_without_yes_it_says_what_it_would_do_and_touches_nothing(self):
        with mock.patch.object(driver, "Device") as device, tempfile.TemporaryDirectory() as out:
            code, printed = self.run_main("--connected", "-s", "phone", "--apk", "a.apk", "--out", out + "/r")
            self.assertFalse(os.path.exists(out + "/r"))
        self.assertEqual(code, 2)
        self.assertIn("覆盖安装开发版 app.msime.android.dev（原来没装的话跑完会留在手机上），清空它的设置和用户数据", printed)
        self.assertIn("默认输入法", printed)
        device.assert_not_called()

    def test_refuses_the_release_package_before_touching_the_device(self):
        listed = mock.Mock(returncode=0, stdout="app.msime.android\n", stderr="")
        with mock.patch.object(driver, "Device") as device, \
                mock.patch.object(device_checks, "aapt2", return_value="aapt2"), \
                mock.patch.object(device_checks.subprocess, "run", return_value=listed), \
                self.assertRaises(SystemExit) as stopped:
            self.run_main("--connected", "--yes", "-s", "phone", "--apk", "release.apk")
        self.assertIn("only the debug package", str(stopped.exception))
        device.assert_not_called()

    def test_a_connected_session_reads_the_log_from_its_start_and_clears_nothing(self):
        device = mock.Mock()
        device.adb.return_value = b""
        session = driver.Session(device, Path("."), {})
        session.log_since = "1700000000.000"
        session.read_log("crash")
        device.adb.assert_called_once_with("logcat", "-b", "crash", "-d", "-T", "1700000000.000", check=True)


class FirstShownSidewaysTest(unittest.TestCase):
    def run_step(self, sdk):
        probe = mock.Mock(rounds=3, component=driver.PAGE)
        probe.device.shell.return_value = f"{sdk}\n"
        with mock.patch.object(check_rotation, "reopen_after_the_keyboard_died", side_effect=[True, False, False]), \
                mock.patch.object(check_rotation, "resting"), redirect_stdout(io.StringIO()):
            result = check_rotation.first_shown_sideways(probe, {})
        self.assertEqual(probe.component, driver.PAGE)
        return result, probe.expect.call_count

    def test_android_15_only_counts_the_lost_focus(self):
        self.assertEqual(self.run_step(35), ("editor lost focus 2 of 3", 0))

    def test_elsewhere_a_lost_focus_is_a_failure(self):
        self.assertEqual(self.run_step(34), ("editor lost focus 2 of 3", 1))


class RestoreTest(unittest.TestCase):
    ORIGINAL = {
        ("secure", "default_input_method"): "other/.Keyboard",
        ("secure", "enabled_input_methods"): "other/.Keyboard;11;22:third/.Keyboard",
        ("secure", "selected_input_method_subtype"): "22",
        ("system", "user_rotation"): "1",
    }

    def phone(self, stuck=()):
        values = dict(self.ORIGINAL)
        commands = []

        def shell(command, data=None, check=True):
            commands.append(command)
            words = shlex.split(command)
            if words[:2] == ["settings", "get"]:
                return values.get((words[2], words[3]), "null") + "\n"
            if words[:2] == ["ime", "set"] and words[2] not in stuck:
                values[("secure", "default_input_method")] = words[2]
            if words[:2] == ["settings", "put"] and words[3] not in stuck:
                values[(words[2], words[3])] = words[4]
            if words[:2] == ["settings", "delete"]:
                values.pop((words[2], words[3]), None)
            return ""

        return mock.Mock(shell=shell), values, commands

    def test_writes_back_what_was_there_including_the_chosen_languages(self):
        device, values, commands = self.phone()
        saved = device_probe.save_device(device)
        values[("secure", "default_input_method")] = "ours/.Debug"
        values[("secure", "enabled_input_methods")] = "other/.Keyboard:ours/.Debug"
        values[("secure", "selected_input_method_subtype")] = "-1"
        values[("secure", "show_ime_with_hard_keyboard")] = "1"
        commands.clear()
        self.assertEqual(device_probe.restore_device(device, saved), [])
        self.assertEqual(values, self.ORIGINAL)
        self.assertFalse([c for c in commands if c.startswith("ime disable")])
        self.assertFalse([c for c in commands if "user_rotation" in c and "put" in c])

    def test_a_value_that_will_not_go_back_is_reported_with_its_command(self):
        device, values, _ = self.phone(stuck=("selected_input_method_subtype",))
        saved = device_probe.save_device(device)
        values[("secure", "selected_input_method_subtype")] = "-1"
        self.assertEqual(device_probe.restore_device(device, saved),
                         [("selected_input_method_subtype", "22",
                           "settings put secure selected_input_method_subtype 22")])

    def test_the_backup_file_stays_until_everything_is_back(self):
        probe = mock.Mock(serial="phone")
        probe.release_screen.side_effect = RuntimeError("gone")
        with tempfile.TemporaryDirectory() as folder, redirect_stdout(io.StringIO()) as printed, \
                mock.patch.object(device_checks, "on_interrupts"):
            out = Path(folder)
            device, values, _ = self.phone(stuck=("selected_input_method_subtype",))
            saved = device_checks.back_up(device, "phone", out)
            values[("secure", "selected_input_method_subtype")] = "-1"
            device_checks.restore(probe, device, saved, out)
            self.assertTrue((out / device_checks.BACKUP).exists())
            with self.assertRaises(SystemExit) as refused:
                device_checks.back_up(device, "another", out)
        self.assertIn('adb -s phone shell "settings put secure selected_input_method_subtype 22"',
                      str(refused.exception))
        self.assertIn('adb -s phone shell "settings put secure enabled_input_methods '
                      "'other/.Keyboard;11;22:third/.Keyboard'\"", str(refused.exception))
        self.assertIn('adb -s phone shell "settings delete secure show_ime_with_hard_keyboard"',
                      str(refused.exception))
        self.assertIn("NOT RESTORED selected_input_method_subtype", printed.getvalue())


class ConnectedSessionTest(unittest.TestCase):
    def commands_of_a_reset(self, connected):
        device = mock.Mock()
        device.shell.side_effect = lambda command, **kwargs: {
            "ime list -a -s": "app.msime.android.dev/.Ime\nother/.Keyboard\n",
            "settings get secure default_input_method": "app.msime.android.dev/.Ime\n",
            "date +%s": "1\n"}.get(command, "")
        session = driver.Session(device, Path("."), {})
        session.connected = connected
        session.reset()
        return " ".join(call.args[0] for call in device.shell.call_args_list)

    def test_a_connected_device_keeps_its_night_mode_and_other_keyboards(self):
        connected = self.commands_of_a_reset(True)
        self.assertNotIn("uimode", connected)
        self.assertNotIn("ime disable", connected)
        emulator = self.commands_of_a_reset(False)
        self.assertIn("cmd uimode night no", emulator)
        self.assertIn("ime disable other/.Keyboard", emulator)

    def test_switching_uses_enabled_keyboards_and_disables_none(self):
        device = FakeDevice()
        probe = device_probe.Probe(device, Path("."), 1, connected=True)
        probe.switch_back(*probe.switch_to_other_keyboard())
        self.assertIn("ime list -s", device.commands)
        self.assertFalse([c for c in device.commands if c.startswith(("ime enable", "ime disable"))])

    def test_the_lock_step_is_skipped(self):
        with self.assertRaises(device_probe.Skip):
            check_height.lock_screen(mock.Mock(connected=True))


class CandidateGridTest(unittest.TestCase):
    def problems(self, texts, preedit, committed):
        probe = mock.Mock()
        probe.state.side_effect = [{"text": text} for text in texts]
        probe.session.result.return_value = {"text": committed + preedit, "preedit": preedit, "committed": committed}
        with mock.patch.object(check_panels, "grid_tap"):
            check_panels.delete_and_pick(probe)
        return [call.args[0] for call in probe.expect.call_args_list]

    def test_delete_and_pick_are_judged_separately(self):
        self.assertEqual(self.problems(["shi", "sh"], "", "是"), [])
        self.assertEqual(self.problems(["shi", "sh"], "sh", ""), ["grid-pick"])
        self.assertEqual(self.problems(["shi", "shi"], "", "是"), ["grid-delete"])


class InsideTheScreenTest(unittest.TestCase):
    PORTRAIT = {"keyboard_top": 1349, "app_keyboard_height": 1051, "editor_bottom": 1349, "text": ""}
    LANDSCAPE = {"keyboard_top": 457, "app_keyboard_height": 623, "editor_bottom": 457, "text": ""}

    def problems(self, reading):
        probe = mock.Mock()
        with mock.patch.object(check_height, "seen", return_value=reading):
            check_height.inside_the_screen(probe, "panel")
        return probe.expect.call_args.args[1]

    def test_the_readings_of_a_panel_that_fits_pass_in_both_orientations(self):
        self.assertEqual(self.problems(self.PORTRAIT), [])
        self.assertEqual(self.problems(self.LANDSCAPE), [])

    def test_a_panel_too_tall_for_the_screen_covers_the_field(self):
        for reading in (self.PORTRAIT, self.LANDSCAPE):
            self.assertEqual(len(self.problems(dict(reading, keyboard_top=0))), 1)


class TouchableRegionTest(unittest.TestCase):
    WINDOW = {"top": 2137, "region": "SkRegion((0,2074,88,2137)(0,2137,1080,2274))"}
    CHIP = [0, 2074, 88, 2137]

    def test_the_composing_chip_may_take_touches_above_the_keyboard(self):
        self.assertEqual(device_probe.takes_touches_above_itself(self.WINDOW, self.CHIP), [])

    def test_anything_else_above_the_keyboard_may_not(self):
        wide = dict(self.WINDOW, region="SkRegion((0,2074,1080,2137)(0,2137,1080,2274))")
        higher = dict(self.WINDOW, region="SkRegion((0,1900,88,2137)(0,2137,1080,2274))")
        for window, chip in ((wide, self.CHIP), (higher, self.CHIP), (self.WINDOW, False)):
            self.assertEqual(len(device_probe.takes_touches_above_itself(window, chip)), 1)

    def test_the_taps_check_looks_up_the_chip_on_screen(self):
        probe = device_probe.Probe(FakeDevice(), Path("."), 1)
        state = {"editorTop": 100, "contentTop": 100, "density": 2.625, "width": 1080, "taps": 0}
        with mock.patch.object(probe, "state", return_value=state), \
                mock.patch.object(probe, "window", return_value=self.WINDOW), \
                mock.patch.object(probe, "node", return_value=self.CHIP) as node:
            self.assertEqual(probe.taps_pass(), [])
        node.assert_called_once_with("preedit_chip")


class HardwareKeyboardTest(unittest.TestCase):
    def run_step(self, window, text):
        probe = mock.Mock()
        probe.window.return_value = window
        probe.state.return_value = {"text": text}
        probe.settled.return_value = dict(SEEN, editor_bottom=1)
        probe.taps_pass.return_value = []
        with mock.patch.object(check_height.time, "sleep"), \
                mock.patch.object(check_height.driver, "wait_for",
                                  side_effect=lambda what, ready, timeout: self.assertTrue(ready(), what)):
            check_height.hardware_keyboard(probe)
        return probe.expect.call_args_list

    def test_no_keyboard_window_fails_and_a_lost_letter_is_a_problem(self):
        with self.assertRaises(AssertionError):
            self.run_step({}, "a")
        shown = {"visible": True, "top": 1500}
        self.assertIn("did not reach", str(self.run_step(shown, "")))
        self.assertNotIn("did not reach", str(self.run_step(shown, "a")))


class RestartCrashTest(unittest.TestCase):
    def test_a_crash_is_looked_for_before_the_next_reset_clears_the_log(self):
        probe = device_probe.Probe(FakeDevice(), Path("."), 1)
        probe.session = mock.Mock()
        probe.session.crashes.return_value = "FATAL EXCEPTION app.msime.android.dev"
        with mock.patch.object(driver, "Session") as session, self.assertRaises(AssertionError):
            probe.use()
        session.assert_not_called()


class SkipAndWaitTest(unittest.TestCase):
    def test_a_keyboard_that_crashed_is_not_a_skip(self):
        def action():
            probe.session = mock.Mock()
            probe.session.crashes.return_value = "FATAL EXCEPTION app.msime.android.dev"
            raise device_probe.Skip("the test page did not stay in split screen")

        with tempfile.TemporaryDirectory() as out, redirect_stdout(io.StringIO()):
            probe = device_probe.Probe(FakeDevice(), Path(out), 1)
            with mock.patch.object(probe, "evidence"):
                probe.step("split", action)
        self.assertEqual(probe.records[0]["status"], "FAIL")
        self.assertIn("FATAL EXCEPTION", probe.records[0]["error"])

    def test_a_skip_does_not_hide_what_was_already_broken(self):
        def action():
            probe.expect("split", ["covered"])
            raise device_probe.Skip("no split")

        with tempfile.TemporaryDirectory() as out, redirect_stdout(io.StringIO()):
            probe = device_probe.Probe(FakeDevice(), Path(out), 1)
            with mock.patch.object(probe, "evidence"):
                probe.step("split", action)
        self.assertEqual(probe.records[0]["status"], "FAIL")

    def test_a_missing_button_is_waited_for_and_named(self):
        probe = device_probe.Probe(FakeDevice(), Path("."), 1)
        with mock.patch.object(probe, "texts", return_value=[]), \
                mock.patch.object(driver.time, "monotonic", side_effect=[0, 1, 100]), \
                mock.patch.object(driver.time, "sleep"), self.assertRaises(driver.Failure) as failed:
            probe.press("删除")
        self.assertEqual(failed.exception.what, "button 删除")


if __name__ == "__main__":
    unittest.main()
