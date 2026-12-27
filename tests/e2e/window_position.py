#!/usr/bin/env python3
"""键盘弹出后停在屏幕哪里：九键、日语、26 键与系统键盘各重开多次。

    bash tests/e2e/emulator.sh python3 tests/e2e/window_position.py --apk app.apk --out results

每次一行 POSITION，记三样：截图上与收起键盘时不同的行（屏幕右缘一列）、系统记的输入法窗口、
应用自己报的键盘与工具栏位置。键盘下沿离屏幕底超过 BOTTOM_SLACK 记为错位，隔几秒再量一次。
"""
import argparse
import os
import re
import struct
import sys
import time
import traceback
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

import driver  # noqa: E402

FIELD = "nolearn"
ROUNDS = 15
FIRST_LOOK, LATE_LOOK = 3, 7
BOTTOM_SLACK = 200
LAYOUTS = {"26": {}, "9": {"keyboard_type": 1}, "japanese": {"japanese_mode": True}}
WINDOW_FIELDS = ("frame=", "Frames:", "mGivenContentInsets", "mGivenVisibleInsets", "mGivenInsetsPending",
                 "mHasSurface", "isVisible", "Requested", "mViewVisibility", "Surface:")


def screen(device):
    raw = device.adb("exec-out", "screencap")
    width, height = struct.unpack_from("<II", raw)
    return raw[len(raw) - width * height * 4:], width, height


def column(picture, x_from_right=3):
    pixels, width, height = picture
    x = width - x_from_right
    return [pixels[(y * width + x) * 4:(y * width + x) * 4 + 3] for y in range(height)]


def covered(baseline, now):
    status_bar = 140
    rows = [y for y in range(status_bar, len(now)) if now[y] != baseline[y]]
    return (rows[0], rows[-1]) if rows else None


def short_of_the_screen(block):
    text = "\n".join(block)
    asked = re.search(r"Requested w=\d+ h=(\d+)", text)
    display = re.search(r"display=\[\d+,(\d+)\]\[\d+,(\d+)\]", text)
    if not asked or not display:
        return True
    return int(asked.group(1)) != int(display.group(2)) - int(display.group(1))


def window_block(device):
    dumped = device.shell("dumpsys window windows", check=False)
    block, inside = [], False
    for line in dumped.splitlines():
        if line.strip().startswith("Window #"):
            inside = "InputMethod}" in line
        if inside:
            block.append(line.strip())
    return block


class Probe:
    def __init__(self, device, out):
        self.device, self.out = device, out
        self.results = []
        self.short = []

    def hidden_baseline(self):
        session = driver.Session(self.device, self.out, {})
        session.reset()
        session.start_page("no_editor")
        driver.wait_for("page without keyboard", session.state, 180)
        time.sleep(5)
        self.baseline = column(screen(self.device))

    def reported(self, session, package):
        tree = session.dump()
        nodes = [n for n in tree.iter("node") if n.get("package") == package]
        if package != driver.PACKAGE:
            boxes = [driver._bounds(n) for n in nodes]
            return (min(b[1] for b in boxes), max(b[3] for b in boxes)) if boxes else None
        named = {n.get("resource-id", "").rpartition("/")[2]: driver._bounds(n) for n in nodes}
        return {name: named.get(name) for name in ("toolbar", "keyboard_view")}

    def measure(self, label, session, package, look):
        picture = screen(self.device)
        rows = covered(self.baseline, column(picture))
        off = rows is None or rows[1] < picture[2] - BOTTOM_SLACK
        block = window_block(self.device)
        summary = " | ".join(line for line in block if line.startswith(WINDOW_FIELDS))
        verdict = "OFF" if off else "ok"
        print(f"POSITION {label} at={look}s screen={rows} app={self.reported(session, package)} {verdict}", flush=True)
        print(f"WINDOW {label} at={look}s {summary}", flush=True)
        if package == driver.PACKAGE and short_of_the_screen(block):
            self.short.append(f"{label}-{look}s")
            print(f"SHORT {label} at={look}s", flush=True)
        if off:
            (self.out / f"{label}-{look}s.png").write_bytes(self.device.adb("exec-out", "screencap", "-p"))
            (self.out / f"{label}-{look}s.window.txt").write_text("\n".join(block), encoding="utf-8")
        return off

    def sample(self, phase, name, number, session, package=driver.PACKAGE):
        label = f"{phase}-{name}-{number:02d}"
        time.sleep(FIRST_LOOK)
        off = self.measure(label, session, package, FIRST_LOOK)
        still = False
        if off:
            time.sleep(LATE_LOOK)
            still = self.measure(label, session, package, FIRST_LOOK + LATE_LOOK)
        self.results.append((phase, name, off, still))

    def restarted(self, phase, name, number):
        session = driver.Session(self.device, self.out, LAYOUTS[name])
        session.reset()
        session.open(FIELD)
        self.sample(phase, name, number, session)
        return session

    def reopened(self, name):
        session = self.restarted("reopen", name, 0)
        for number in range(1, ROUNDS + 1):
            self.device.shell("input keyevent KEYCODE_BACK")
            time.sleep(1)
            session.start_page(FIELD)
            session.await_keyboard(FIELD, driver.OPEN_TIMEOUT)
            self.sample("reopen", name, number, session)

    def system_keyboard(self):
        others = [n for n in self.device.shell("ime list -a -s").split() if not n.startswith(driver.PACKAGE + "/")]
        latin = next((n for n in others if "latin" in n.lower()), None)
        if latin is None:
            print(f"SYSTEM keyboard not found among {others}", flush=True)
            return
        package = latin.partition("/")[0]
        print(f"SYSTEM {latin}", flush=True)
        session = driver.Session(self.device, self.out, {})
        for number in range(1, ROUNDS + 1):
            self.device.shell(f"am force-stop {driver.PACKAGE}; am force-stop {package}")
            self.device.shell(f"ime enable {latin}; ime set {latin}")
            session.start_page(FIELD)
            driver.wait_for("system keyboard shown", lambda: (session.state() or {}).get("imeVisible"), 120)
            self.sample("system", "latin", number, session, package)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apk", required=True)
    parser.add_argument("--out", required=True)
    parser.add_argument("--adb", default="adb")
    parser.add_argument("-s", "--serial", default=os.environ.get("ANDROID_SERIAL"))
    args = parser.parse_args()
    driver.require_owned(args.serial, os.environ)
    out = Path(args.out).resolve()
    out.mkdir(parents=True, exist_ok=True)
    device = driver.Device(args.adb, args.serial)
    device.become_root()
    driver.use_chinese(device)
    device.become_root()
    device.shell("svc power stayon true; settings put global window_animation_scale 0; "
                 "settings put global transition_animation_scale 0; settings put global animator_duration_scale 0")
    driver.settle(device)
    device.adb("install", "--no-incremental", "-r", "-t", str(Path(args.apk).resolve()), timeout=600)
    probe = Probe(device, out)
    probe.hidden_baseline()
    plan = [("first", lambda: probe.restarted("first", "26", 1))]
    plan += [(f"restart-{name}-{number}", lambda name=name, number=number: probe.restarted("restart", name, number))
             for name in ("9", "japanese", "26") for number in range(1, ROUNDS + 1)]
    plan += [(f"switch-{name}-{number}", lambda name=name, number=number: probe.restarted("switch", name, number))
             for number in range(1, ROUNDS + 1) for name in ("26", "9", "japanese")]
    plan += [(f"reopen-{name}", lambda name=name: probe.reopened(name)) for name in LAYOUTS]
    plan += [("system", probe.system_keyboard)]
    failed = []
    for name, step in plan:
        try:
            step()
        except Exception:
            traceback.print_exc()
            failed.append(name)
    for phase, name in dict.fromkeys((r[0], r[1]) for r in probe.results):
        taken = [r for r in probe.results if r[:2] == (phase, name)]
        print(f"SUMMARY {phase} {name}: off {sum(r[2] for r in taken)}/{len(taken)}, "
              f"still off later {sum(r[3] for r in taken)}", flush=True)
    print(f"SUMMARY SHORT {len(probe.short)}: {probe.short}", flush=True)
    print(f"SUMMARY failed steps: {failed}", flush=True)
    return 1 if failed or probe.short or any(r[2] for r in probe.results) else 0


if __name__ == "__main__":
    sys.exit(main())
