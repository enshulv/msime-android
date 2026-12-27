import contextlib
import io
import os
import struct
import sys
import tempfile
import unittest
import xml.etree.ElementTree as ET
import zlib
from pathlib import Path
from unittest import mock

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import ui_audit  # noqa: E402

PACKAGE = "app.msime.android.dev"


def node(bounds, text="", clickable=False, package=PACKAGE, enabled=True):
    x0, y0, x1, y1 = bounds
    return (f'<node package="{package}" text="{text}" content-desc="" resource-id="" class="android.view.View" '
            f'clickable="{str(clickable).lower()}" enabled="{str(enabled).lower()}" '
            f'bounds="[{x0},{y0}][{x1},{y1}]" />')


def tree(*nodes):
    return ET.fromstring("<displays>" + "".join(nodes) + "</displays>")


def kinds(*nodes, density=2.0):
    return [kind for kind, _, _ in ui_audit.layout_findings(tree(*nodes), PACKAGE, density, (400, 800))]


def screen(colours, width, height):
    return b"".join(bytes(colours(x, y)) + b"\xff" for y in range(height) for x in range(width))


class Layout(unittest.TestCase):
    def test_a_target_of_48dp_passes_and_one_dp_less_is_reported(self):
        self.assertEqual([], kinds(node((0, 0, 96, 96), "ok", clickable=True)))
        self.assertEqual(["small-target"], kinds(node((0, 0, 96, 94), "low", clickable=True)))

    def test_text_past_the_right_edge_is_off_screen(self):
        self.assertEqual(["off-screen"], kinds(node((300, 0, 402, 40), "cut")))

    def test_two_texts_sharing_area_overlap_but_touching_ones_do_not(self):
        self.assertEqual(["overlap"], kinds(node((0, 0, 100, 40), "a"), node((50, 20, 150, 60), "b")))
        self.assertEqual([], kinds(node((0, 0, 100, 40), "a"), node((100, 0, 200, 40), "b")))

    def test_a_control_without_any_words_is_unlabelled(self):
        self.assertEqual(["unlabelled"], kinds(node((0, 0, 96, 96), clickable=True)))

    def test_other_applications_are_ignored(self):
        self.assertEqual([], kinds(node((0, 0, 10, 10), "x", clickable=True, package="com.android.systemui")))


class Coverage(unittest.TestCase):
    def result(self, screen, **extra):
        return {"variant": "light", "screen": screen, **extra}

    def test_everything_seen_is_complete(self):
        results = [self.result("home"), self.result("keyboard-letters")]

        lines, complete = ui_audit.coverage(["light"], ["home"], ["keyboard-letters"], results)

        self.assertTrue(complete)
        self.assertEqual(["页面：应看 1 个，看到 1 个", "键盘面板：应看 1 个，看到 1 个"], lines)

    def test_a_page_that_did_not_open_is_named_and_fails_the_run(self):
        results = [self.result("home", error="does not exist"), self.result("keyboard-letters")]

        lines, complete = ui_audit.coverage(["light"], ["home"], ["keyboard-letters"], results)

        self.assertFalse(complete)
        self.assertEqual("页面：应看 1 个，看到 0 个，缺 light home", lines[0])

    def test_no_results_at_all_do_not_pass(self):
        self.assertFalse(ui_audit.coverage(["light"], ["home"], ["keyboard-letters"], [])[1])
        self.assertFalse(ui_audit.coverage(["light"], [], [], [])[1])

    def test_the_scheme_editor_is_opened_on_a_scheme(self):
        screens = {name: extras for name, _, extras in ui_audit.page_screens(ui_audit.MANIFEST.read_text("utf-8"))}

        self.assertEqual(["--es", "name", "audit", "--ei", "template", "0"], screens["shuangpinlayouteditor"])

    def test_a_page_is_started_by_its_class_name_not_by_the_application_id(self):
        self.assertEqual("app.msime.android.home.HomeActivity", ui_audit.component(".home.HomeActivity"))

    def test_a_portrait_screen_does_not_count_as_the_landscape_one(self):
        ui_audit.require_landscape({"landscape": True}, 2400, 1080)
        ui_audit.require_landscape({}, 1080, 2400)
        with self.assertRaises(ValueError):
            ui_audit.require_landscape({"landscape": True}, 1080, 2400)

    def test_the_test_page_behind_the_keyboard_is_not_judged(self):
        field = node((0, 0, 10, 10), "text").replace('resource-id=""', 'resource-id="android:id/edit"')
        dump = tree("<window>" + field + "</window>", "<window>" + node((0, 0, 96, 96), "key") + "</window>")

        texts = [n.get("text") for n in ui_audit.without_test_page(dump).iter("node")]

        self.assertEqual(["key"], texts)


class Contrast(unittest.TestCase):
    def findings(self, ink, enabled=True):
        pixels = screen(lambda x, y: ink if x < 4 else (255, 255, 255), 20, 20)
        return ui_audit.contrast_findings(tree(node((0, 0, 20, 20), "word", enabled=enabled)), PACKAGE, pixels, 20, 20)

    def test_black_on_white_passes(self):
        self.assertEqual([], self.findings((0, 0, 0)))

    def test_light_grey_on_white_is_reported_with_its_ratio(self):
        self.assertEqual([("contrast", "word", 1.61)], self.findings((204, 204, 204)))

    def test_disabled_text_is_not_reported(self):
        self.assertEqual([], self.findings((204, 204, 204), enabled=False))


class Device:
    def adb(self, *args, **_):
        return struct.pack("<IIII", 8, 8, 1, 0) + bytes([255]) * 8 * 8 * 4

    def shell(self, command, **_):
        return '<?xml version="1.0"?><displays>' + node((0, 0, 8, 8), "a", clickable=True) + "</displays>"


class Capture(unittest.TestCase):
    def test_one_capture_saves_the_screen_and_returns_what_is_wrong_with_it(self):
        with tempfile.TemporaryDirectory() as folder:
            findings, seen, size = ui_audit.capture(Device(), Path(folder), "page", 1.0, {})

            self.assertTrue((Path(folder) / "page.png").is_file())
        self.assertEqual((8, 8), size)
        self.assertEqual([("a", "[0,0][8,8]")], seen)
        self.assertEqual(["small-target", "contrast"], [kind for kind, _, _ in findings])


class Turning(unittest.TestCase):
    def test_a_landscape_capture_waits_for_the_screen_to_turn(self):
        upright, turned = screen(lambda x, y: (10, 20, 30), 4, 8), screen(lambda x, y: (10, 20, 30), 8, 4)
        shots = [upright, upright, turned]

        class Turns(Device):
            def adb(self, *args, **_):
                header = struct.pack("<IIII", 8, 4, 1, 0) if len(shots) == 1 else struct.pack("<IIII", 4, 8, 1, 0)
                return header + shots.pop(0)

        with tempfile.TemporaryDirectory() as folder, mock.patch.object(ui_audit.time, "sleep"):
            _, _, size = ui_audit.capture(Turns(), Path(folder), "page", 1.0, {"landscape": True})

        self.assertEqual((8, 4), size)


class Lost(unittest.TestCase):
    def test_a_rotation_lost_mid_run_is_asked_for_again(self):
        asked = []

        class Stuck(Device):
            def shell(self, command, **_):
                if "user-rotation" in command:
                    asked.append(command)
                return Device.shell(self, command)

            def adb(self, *args, **_):
                turned = any(command.endswith("lock 1") for command in asked)
                width, height = (8, 4) if turned else (4, 8)
                return struct.pack("<IIII", width, height, 1, 0) + bytes([255]) * width * height * 4

        with tempfile.TemporaryDirectory() as folder, mock.patch.object(ui_audit.time, "sleep"):
            _, _, size = ui_audit.capture(Stuck(), Path(folder), "page", 1.0, {"landscape": True})

        self.assertEqual((8, 4), size)

    def test_a_screen_that_never_turns_is_kept_as_evidence(self):
        class Upright(Device):
            def adb(self, *args, **_):
                return struct.pack("<IIII", 4, 8, 1, 0) + bytes([255]) * 4 * 8 * 4

        with tempfile.TemporaryDirectory() as folder, mock.patch.object(ui_audit.time, "sleep"):
            with self.assertRaises(ValueError):
                ui_audit.capture(Upright(), Path(folder), "page", 1.0, {"landscape": True})

            self.assertTrue((Path(folder) / "page-not-turned.png").is_file())


class Ink(unittest.TestCase):
    def test_a_little_dark_text_in_a_wide_box_is_still_read(self):
        pixels = screen(lambda x, y: (0, 0, 0) if y == 0 and x < 60 else (255, 255, 255), 400, 100)

        self.assertGreater(ui_audit.text_contrast(pixels, 400, 100, (0, 0, 400, 100)), 20)


class Files(unittest.TestCase):
    def test_the_screenshot_is_halved_and_keeps_its_colours(self):
        pixels = screen(lambda x, y: (10, 20, 30), 4, 4)

        png = ui_audit.half_png(pixels, 4, 4)

        start = png.index(b"IDAT") + 4
        self.assertEqual(b"\x00" + b"\x0a\x14\x1e" * 2 + b"\x00" + b"\x0a\x14\x1e" * 2,
                         zlib.decompressobj().decompress(png[start:]))

    def test_results_printed_into_a_log_come_back_out(self):
        with tempfile.TemporaryDirectory() as folder:
            source, target = Path(folder) / "out", Path(folder) / "back"
            source.mkdir()
            (source / "findings.txt").write_bytes(os.urandom(9000))
            printed = io.StringIO()
            with contextlib.redirect_stdout(printed):
                ui_audit.emit(source)
            log = "".join(f"heavy\tUNKNOWN STEP\t2026-12-27T00:00:00Z {line}\n"
                          for line in printed.getvalue().splitlines())

            ui_audit.unpack(log, target)

            self.assertEqual((source / "findings.txt").read_bytes(), (target / "findings.txt").read_bytes())

    def test_every_activity_of_the_manifest_is_a_screen_without_a_list_to_maintain(self):
        manifest = ('<manifest xmlns:android="http://schemas.android.com/apk/res/android"><application>'
                    '<activity android:name=".home.ReleasedDataActivity"/>'
                    '<activity android:name=".home.MicPermissionActivity"/></application></manifest>')

        names = [name for name, _, _ in ui_audit.page_screens(manifest)]

        self.assertIn("releaseddata", names)
        self.assertNotIn("micpermission", names)
        self.assertEqual(len(ui_audit.SETTING_PAGES) + 1, len(names))


if __name__ == "__main__":
    unittest.main()
