#!/usr/bin/env python3
"""横屏行高改动的前后对比图与量数。先后装修改前、修改后两个调试包，在一种屏宽下各拍一遍。

    bash tests/e2e/emulator.sh python3 tests/e2e/landscape_shots.py --before a.apk --after b.apk --width 411 --out results

产物：<before|after>-<版式>-<状态>.png、measures.json、日志里的 CHECK 行。
"""
import argparse
import json
import os
import struct
import sys
import time
import traceback
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

import driver  # noqa: E402
import keyboard  # noqa: E402

# pixel_6 的短边是 1080 像素
DENSITY = {411: 420, 360: 480}
LAYOUTS = {"nine": ({"keyboard_type": 1}, "64426", ("2", "5", "8", "space", "0")),
           "qwerty": ({}, "nihao", ("t", "g", "v", "space"))}


class Shots:
    def __init__(self, device, out):
        self.d, self.out = device, out
        self.measures, self.failed, self.frames = {}, [], {}

    def check(self, name, passed, detail):
        print(f"CHECK {name}: {'ok' if passed else 'FAIL'} {detail}", flush=True)
        if not passed:
            self.failed.append(name)

    def node(self, session, name):
        session._nodes = {}
        return session.find(driver.ID + name)

    def key_point(self, session, layout, name):
        """横向位置照键盘几何（九键要扣掉左侧标点列），纵向取所在行那一条的正中，行距怎样改都落在本行。"""
        x0, y0, x1, y1 = driver._bounds(self.node(session, "keyboard_view"))
        column = self.node(session, "reading_column")
        if layout == "nine" and column is not None:
            x0 = driver._bounds(column)[2]
        density = session.density()
        rows = keyboard.LAYOUTS[layout]
        row = next(i for i, keys in enumerate(rows) if name in [key for key, _ in keys])
        x = keyboard.center(keyboard.key_rects(layout, (x0, y0, x1, y1), density)[name])[0]
        band = (y1 - y0 - 5 * density) / len(rows)
        return x, y0 + (row + 0.5) * band

    def tap(self, session, layout, name):
        session.tap_xy(self.key_point(session, layout, name))
        time.sleep(1.2)

    def measure(self, session, name):
        session._nodes = {}
        tree = session.dump()
        facts = {"density": session.density()}
        for view in ("toolbar", "candidate_view", "keyboard_view", "reading_column"):
            node = session.find(driver.ID + view, tree=tree)
            if node is not None:
                facts[view] = driver._bounds(node)
        editor = next((n for n in tree.iter("node")
                       if n.get("package") == driver.PACKAGE and n.get("class") == "android.widget.EditText"), None)
        if editor is not None:
            facts["editor"] = driver._bounds(editor)
        column = session.find(driver.ID + "reading_column", tree=tree)
        if column is not None:
            # 无障碍树给的是裁掉看不见部分后的边界：最后一项矮下去多少就是露出多少
            facts["column_items"] = [[n.get("text"), driver._bounds(n)[3] - driver._bounds(n)[1]]
                                     for n in column.iter("node") if n.get("text")]
        self.measures[name] = facts
        return facts

    def shoot(self, name):
        time.sleep(1.5)
        (self.out / f"{name}.png").write_bytes(self.d.adb("exec-out", "screencap", "-p"))
        raw = self.d.adb("exec-out", "screencap")
        width, height = struct.unpack("<II", raw[:8])
        self.frames[name] = (width, height, raw[len(raw) - width * height * 4:])
        self.check(f"{name}-orientation", (width > height) == ("-land-" in name), f"screen {width}x{height}")
        print(f"SHOT {name}", flush=True)

    def rotate(self, value):
        self.d.shell("input keyevent KEYCODE_HOME")
        self.d.shell(f"settings put system user_rotation {value}")
        time.sleep(4)

    def open(self, session, landscape):
        # 桌面锁定竖屏，在桌面上转没有用：先开应用再转。转完键盘可能收起，等画面真的转过来后重新打开输入框
        session.open("text")
        self.d.shell(f"settings put system user_rotation {1 if landscape else 0}")
        driver.wait_for("rotation", lambda: self.turned(session, landscape), 30)
        session.open("text")
        driver.wait_for("rotation kept", lambda: self.turned(session, landscape), 30)
        time.sleep(2)

    @staticmethod
    def turned(session, landscape):
        state = session.state()
        return bool(state) and (state["width"] > state["height"]) == landscape

    def look(self, label, layout):
        prefs, keys, rows = LAYOUTS[layout]
        session = driver.Session(self.d, self.out, prefs)
        session.reset()
        session.use_layout(layout)

        name = f"{label}-{layout}-portrait"
        self.open(session, False)
        self.shoot(name)
        self.measure(session, name)

        self.open(session, True)
        name = f"{label}-{layout}-land-idle"
        self.shoot(name)
        facts = self.measure(session, name)
        width, height, _ = self.frames[name]
        kx0, ky0, kx1, ky1 = facts["keyboard_view"]
        self.check(f"{name}-rows-on-screen", 0 <= ky0 and ky1 <= height, f"keyboard_view {facts['keyboard_view']} "
                   f"screen {width}x{height}")
        if "editor" in facts:
            ex0, ey0, ex1, ey1 = facts["editor"]
            top = facts.get("toolbar", facts["keyboard_view"])[1]
            self.check(f"{name}-editor-not-covered", min(ey1, top) - ey0 > 0,
                       f"editor y {ey0}..{ey1}, keyboard top {top}, visible {max(0, min(ey1, top) - ey0)}px")

        for key in keys:
            self.tap(session, layout, key)
        name = f"{label}-{layout}-land-composing"
        composing = session.result()
        self.shoot(name)
        self.measure(session, name)
        self.check(f"{name}-composing", bool(composing and composing["preedit"]), composing)

        # 每一行点一下中间的键，文字或组字要有变化
        session.reset()
        session.use_layout(layout)
        self.open(session, True)
        for key in rows:
            before = session.result()
            self.tap(session, layout, key)
            after = session.result()
            self.check(f"{label}-{layout}-land-row-{key}", after != before, f"{before} -> {after}")
        self.rotate(0)

    def portrait_same(self, layout):
        a, b = self.frames.get(f"before-{layout}-portrait"), self.frames.get(f"after-{layout}-portrait")
        facts = self.measures.get(f"before-{layout}-portrait")
        if not a or not b or not facts:
            self.check(f"{layout}-portrait-unchanged", False, "a portrait picture is missing")
            return
        width = a[0]
        top = facts.get("toolbar", facts["keyboard_view"])[1]
        bottom = facts["keyboard_view"][3]
        start, end = top * width * 4, bottom * width * 4
        different = sum(1 for i in range(start, end, 4) if a[2][i:i + 3] != b[2][i:i + 3])
        self.check(f"{layout}-portrait-unchanged", a[:2] == b[:2] and different == 0,
                   f"{different} of {(end - start) // 4} pixels differ in y {top}..{bottom}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--before", required=True)
    parser.add_argument("--after", required=True)
    parser.add_argument("--width", required=True, type=int, choices=sorted(DENSITY))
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
                 "settings put global transition_animation_scale 0; settings put global animator_duration_scale 0; "
                 "settings put system accelerometer_rotation 0")
    device.shell(f"wm density {DENSITY[args.width]}")
    driver.settle(device)
    shots = Shots(device, out)
    for label, apk in (("before", args.before), ("after", args.after)):
        device.adb("uninstall", driver.PACKAGE, check=False)
        device.adb("install", "--no-incremental", "-r", "-t", str(Path(apk).resolve()), timeout=600)
        for layout in LAYOUTS:
            try:
                shots.look(label, layout)
            except Exception:
                traceback.print_exc()
                shots.failed.append(f"{label}-{layout}")
                (out / f"failed-{label}-{layout}.png").write_bytes(device.adb("exec-out", "screencap", "-p"))
                shots.rotate(0)
    for layout in LAYOUTS:
        shots.portrait_same(layout)
    (out / "measures.json").write_text(json.dumps(shots.measures, ensure_ascii=False, indent=1), encoding="utf-8")
    print(f"MEASURES {json.dumps(shots.measures, ensure_ascii=False)}", flush=True)
    # 修改前的包按行点按、露出半项等本来就可能不过，只有修改后的和竖屏对比决定红绿
    red = [name for name in shots.failed if not name.startswith("before-")]
    print(f"SUMMARY failed: {shots.failed}", flush=True)
    return 1 if red else 0


if __name__ == "__main__":
    sys.exit(main())
