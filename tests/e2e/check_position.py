"""键盘窗口停在屏幕哪里：26 键、九键、日语各反复重启、切换、收起再弹。

每次记三样：截图上与收起键盘时不同的行（屏幕右缘一列）、系统记的键盘顶端、应用收到的键盘高度。
键盘下沿要在屏幕底部，同一种布局的顶端和高度每次都要一样。
"""
import struct
import time

import driver
from device_probe import moved

FIELD = "nolearn"
LAYOUTS = {"26": {}, "9": {"keyboard_type": 1}, "japanese": {"japanese_mode": True}}
STATUS_BAR_DP = 55
BOTTOM_SLACK_DP = 80


def column(raw, from_right=3):
    width, height = struct.unpack_from("<II", raw)
    pixels = raw[len(raw) - width * height * 4:]
    x = width - from_right
    return [pixels[(y * width + x) * 4:(y * width + x) * 4 + 3] for y in range(height)]


def changed_rows(baseline, now, skip):
    rows = [y for y in range(skip, len(now)) if now[y] != baseline[y]]
    return (rows[0], rows[-1]) if rows else None


def off_bottom(rows, height, slack):
    if rows is None:
        return ["the screenshot shows no keyboard"]
    if rows[1] < height - slack:
        return [f"the keyboard ends at row {rows[1]} of a {height} row screen"]
    return []


class Position:
    def __init__(self, probe):
        self.probe = probe
        self.baseline = None
        self.first = {}

    def screen(self):
        return column(self.probe.device.adb("exec-out", "screencap"))

    def hidden(self):
        self.probe.use()
        self.probe.session.start_page("no_editor")
        driver.wait_for("page without keyboard", self.probe.session.state, 180)
        time.sleep(5)
        self.baseline = self.screen()

    def sample(self, label, layout):
        probe = self.probe
        now = probe.settled(label)
        density = probe.state()["density"]
        picture = self.screen()
        rows = changed_rows(self.baseline, picture, int(STATUS_BAR_DP * density))
        probe.measure(label, screen_rows=rows)
        problems = off_bottom(rows, len(picture), int(BOTTOM_SLACK_DP * density))
        problems += moved(self.first.setdefault(layout, now), now)
        if problems:
            probe.session.shot(label)
        probe.expect(label, problems)

    def open(self, label, layout):
        self.probe.use(LAYOUTS[layout])
        self.probe.session.open(FIELD)
        self.sample(label, layout)

    def restarted(self, layout):
        for number in range(1, self.probe.rounds + 1):
            self.open(f"restart-{layout}-{number:02d}", layout)

    def switched(self):
        for number in range(1, self.probe.rounds + 1):
            for layout in LAYOUTS:
                self.open(f"switch-{layout}-{number:02d}", layout)

    def reopened(self, layout):
        self.open(f"reopen-{layout}-00", layout)
        session = self.probe.session
        for number in range(1, self.probe.rounds + 1):
            self.probe.device.shell("input keyevent KEYCODE_BACK")
            time.sleep(1)
            session.start_page(FIELD)
            session.await_keyboard(FIELD, driver.OPEN_TIMEOUT)
            self.sample(f"reopen-{layout}-{number:02d}", layout)


def run(probe):
    probe.rotate_screen(False)
    position = Position(probe)
    position.hidden()
    for layout in LAYOUTS:
        probe.step(f"restart-{layout}", lambda layout=layout: position.restarted(layout))
    probe.step("switch-layouts", position.switched)
    for layout in LAYOUTS:
        probe.step(f"reopen-{layout}", lambda layout=layout: position.reopened(layout))
