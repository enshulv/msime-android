#!/usr/bin/env python3
"""只拍图给人看：首页与设置页的三种状态、长网址行、旧版数据页 AI 那一句、词库页签。不判红绿。

    bash tests/e2e/emulator.sh python3 tests/e2e/ui_shots.py --apk app-debug.apk --out results
"""
import argparse
import os
import sys
import time
import traceback
import xml.etree.ElementTree as ET
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

import driver  # noqa: E402

APP = driver.PACKAGE
HOME = APP + "/app.msime.android.home.HomeActivity"
SETTINGS = APP + "/app.msime.android.settings.SettingsActivity"
DICTIONARY = APP + "/app.msime.android.dictionary.DictionaryActivity"
RELEASED = APP + "/app.msime.android.ime.ReleasedDataActivity"


class Camera:
    def __init__(self, device, out):
        self.d, self.out, self.failed = device, out, []
        listed = device.shell("ime list -a -s").split()
        self.ours = driver.keyboard_of(" ".join(listed))
        self.system = sorted((x for x in listed if x != self.ours), key=lambda x: "latin" not in x.lower())[0]

    def shot(self, name):
        time.sleep(1)
        (self.out / f"{name}.png").write_bytes(self.d.adb("exec-out", "screencap", "-p"))
        print(f"SHOT {name}", flush=True)

    def nodes(self):
        out = self.d.shell("uiautomator dump --windows /sdcard/e2e.xml >/dev/null 2>&1; "
                           "cat /sdcard/e2e.xml; rm /sdcard/e2e.xml", check=False)
        try:
            return list(ET.fromstring(out[out.index("<?xml"):]).iter("node"))
        except (ValueError, ET.ParseError):
            return []

    def tap(self, wanted):
        def find():
            return next((n for n in self.nodes() if wanted in (n.get("text") or "")), None)
        x0, y0, x1, y1 = driver._bounds(driver.wait_for(f"{wanted} on screen", find, 20))
        self.d.shell(f"input tap {(x0 + x1) // 2} {(y0 + y1) // 2}")
        time.sleep(2)

    def start(self, activity, extra="", wait=4):
        self.d.shell(f"am start -W -f 0x10008000 -n {activity} {extra}")
        time.sleep(wait)

    def keyboard(self, state):
        self.d.shell(f"ime set {self.system}")
        if state == "not-enabled":
            self.d.shell(f"ime disable {self.ours}")
        else:
            self.d.shell(f"ime enable {self.ours}")
        if state == "ready":
            self.d.shell(f"ime set {self.ours}")

    def font(self, scale):
        self.d.shell(f"settings put system font_scale {scale}")
        time.sleep(2)

    def night(self, on):
        self.d.shell(f"cmd uimode night {'yes' if on else 'no'}")
        time.sleep(2)

    def rotate(self, value):
        self.d.shell(f"settings put system accelerometer_rotation 0; settings put system user_rotation {value}")
        self.d.shell(f"wm user-rotation lock {value}", check=False)
        time.sleep(5)

    def part(self, name, action):
        """一组拍不成不挡别的组。"""
        try:
            action()
        except Exception:
            traceback.print_exc()
            self.failed.append(name)
            self.shot(f"failed-{name}")

    # 各组

    def states(self):
        for dark in (False, True):
            theme = "dark" if dark else "light"
            self.night(dark)
            for page, activity in (("home", HOME), ("settings", SETTINGS)):
                for state in ("not-enabled", "not-current", "ready"):
                    self.keyboard(state)
                    self.start(activity)
                    self.shot(f"{page}-{state}-{theme}")
                self.keyboard("not-enabled")
                self.font(1.3)
                self.start(activity)
                self.shot(f"{page}-not-enabled-{theme}-font130")
                self.font(1.0)
        self.night(False)

    def buttons(self):
        for page, activity in (("home", HOME), ("settings", SETTINGS)):
            self.keyboard("not-enabled")
            self.start(activity)
            self.tap("去启用")
            self.shot(f"{page}-after-enable-button")
            self.d.shell(f"ime enable {self.ours}")
            self.d.shell("input keyevent KEYCODE_BACK")
            time.sleep(3)
            self.shot(f"{page}-back-from-list")
            self.keyboard("not-current")
            self.start(activity)
            self.tap("切换键盘")
            self.shot(f"{page}-after-switch-button")
            self.tap("水杉")
            time.sleep(2)
            self.shot(f"{page}-back-from-picker")

    def long_url(self):
        self.keyboard("ready")
        for page in ("ABOUT", "ONLINE", "VOICE"):
            self.start(SETTINGS, f"--es page {page}")
            for number in range(3):
                self.shot(f"setting-{page.lower()}-{number + 1}")
                self.d.shell("input swipe 540 1900 540 600 400")
                time.sleep(1)

    def ai_sentence(self):
        """这一页要有旧版数据才说到 AI。这里放一份只开了 AI 开关的假旧配置，只为拍这句话。"""
        self.d.shell(f"pm clear {APP}")
        state = "files/bootstrap/state"
        self.d.run_as(f"mkdir -p {state} && cat > {state}/preferences.json",
                      data=b'{"ai_assistant":{"enabled":true}}')
        self.start(HOME, wait=20)
        self.start(RELEASED)
        for number in range(4):
            self.shot(f"released-data-{number + 1}")
            if any("旧版的 AI" in (n.get("text") or "") for n in self.nodes()):
                return
            self.d.shell("input swipe 540 1900 540 700 400")
            time.sleep(1)
        raise AssertionError("the AI sentence is not on the page")

    def tabs(self):
        self.d.shell(f"pm clear {APP}")
        self.keyboard("ready")
        self.start(DICTIONARY, wait=15)
        self.shot("dictionary-default-font")
        self.font(1.3)
        self.start(DICTIONARY, wait=8)
        self.shot("dictionary-font130")
        bar = next(n for n in self.nodes() if (n.get("resource-id") or "").endswith(":id/dictionary_tabs"))
        x0, y0, x1, y1 = driver._bounds(bar)
        middle = (y0 + y1) // 2
        for _ in range(2):
            self.d.shell(f"input swipe {x1 - 60} {middle} {x0 + 60} {middle} 300")
            time.sleep(1)
        self.shot("dictionary-font130-scrolled-right")
        self.rotate(1)
        self.shot("dictionary-font130-landscape")
        self.rotate(0)
        self.shot("dictionary-font130-turned-back")
        self.font(1.0)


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
    camera = Camera(device, out)
    for name in ("states", "buttons", "long_url", "ai_sentence", "tabs"):
        camera.part(name, getattr(camera, name))
    print(f"SUMMARY failed parts: {camera.failed}", flush=True)
    return 1 if camera.failed else 0


if __name__ == "__main__":
    sys.exit(main())
