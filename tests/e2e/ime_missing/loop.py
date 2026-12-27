#!/usr/bin/env python3
"""反复打开测试页，数“系统说键盘已显示、无障碍树里没有输入法窗口”出现了几次。

几种键盘在同一台模拟器上按小段轮换，段的次序每轮打乱；开法（只靠系统自动弹、页面再调一次 showSoftInput）与
CPU 是否加压也在段之间轮换。出现时当场存状态。只在 emulator.sh 起的模拟器上跑。
"""
import argparse
import collections
import json
import os
import random
import re
import sys
import time
import uuid
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))

import driver  # noqa: E402

PAGE_PACKAGE = "app.msime.android.dev"
BLOCK = 20
WARM = 2
CONFIRM_AFTER = (2.0, 6.0)
MOST_CAPTURES = 40


class Loop:
    def __init__(self, args):
        self.args = args
        self.device = driver.Device(args.adb, args.serial)
        self.out = Path(args.out)
        self.out.mkdir(parents=True, exist_ok=True)
        self.log = (self.out / "cycles.jsonl").open("a", encoding="utf-8")
        self.random = random.Random(args.seed)
        self.spinners = []
        self.captures = 0
        self.tally = collections.Counter()

    def sh(self, command, check=False, timeout=60):
        return self.device.adb("shell", command, check=check, timeout=timeout).decode(errors="replace")

    def save(self, name, text):
        (self.out / name).write_text(text, encoding="utf-8")

    # 读数

    def tree(self):
        """带全部窗口的界面树；读不到返回 None，不当成“没有键盘”。"""
        out = self.sh("uiautomator dump --windows /sdcard/w.xml >/dev/null 2>&1; cat /sdcard/w.xml; rm /sdcard/w.xml")
        return out if "<?xml" in out and "<window " in out else None

    def system_says(self):
        out = self.sh("dumpsys input_method | grep -E 'mInputShown=|mWindowVisible=|mIsInputViewShown=|mDecorViewVisible='")
        return {key: value == "true" for key, value in re.findall(r"(\w+)=(true|false)", out)}

    def window_says(self):
        out = self.sh("dumpsys window InputMethod | grep -E 'mHasSurface|isOnScreen|isVisible|mDrawState|shown='")
        flags = {key: value for key, value in re.findall(r"(mHasSurface|isOnScreen|isVisible|mDrawState|shown)=(\w+)", out)}
        return flags

    def page_state(self, nonce):
        try:
            state = json.loads(self.sh(f"cat /data/data/{PAGE_PACKAGE}/files/e2e_state.json 2>/dev/null"))
        except ValueError:
            return None
        return state if state.get("nonce") == nonce else None

    def reading(self, nonce):
        tree = self.tree()
        state = self.page_state(nonce) or {}
        return tree, {"tree": None if tree is None else 'type="TYPE_INPUT_METHOD"' in tree,
                      "system": self.system_says(), "window": self.window_says(),
                      "page_focus": state.get("windowFocus"), "page_ime": state.get("imeVisible")}

    # 动作

    def open_page(self, auto):
        nonce = uuid.uuid4().hex[:12]
        self.sh(f"am start -W -f 0x10008000 -n {driver.PAGE} --es field text --es nonce {nonce} "
                f"--ez auto {'true' if auto else 'false'}")
        return nonce

    def load(self, on):
        if on and not self.spinners:
            for _ in range(int(os.environ.get("E2E_CORES", "4"))):
                pid = self.sh("nohup sh -c 'while :; do :; done' >/dev/null 2>&1 & echo $!").strip()
                self.spinners.append(pid)
        elif not on and self.spinners:
            self.sh("kill -9 " + " ".join(self.spinners))
            self.spinners = []

    def choose(self, ime):
        self.sh(f"ime enable {ime}; ime set {ime}", check=True)
        current = driver.default_keyboard(self.device)
        if current != ime:
            raise SystemExit(f"default keyboard is {current}, wanted {ime}")

    # 当场取证

    def capture(self, number, ime, nonce, record):
        name = f"event-{number:05}"
        folder = self.out / name
        folder.mkdir(exist_ok=True)

        def keep(file, command, timeout=120):
            try:
                (folder / file).write_text(self.sh(command, timeout=timeout), encoding="utf-8")
            except Exception as error:
                (folder / file).write_text(f"not captured: {error!r}", encoding="utf-8")
        keep("window-inputmethod.txt", "dumpsys window InputMethod")
        keep("window-windows.txt", "dumpsys window windows")
        keep("surfaceflinger-list.txt", "dumpsys SurfaceFlinger --list")
        keep("surfaceflinger.txt", "dumpsys SurfaceFlinger")
        keep("input_method.txt", "dumpsys input_method")
        keep("activity-top.txt", "dumpsys activity top")
        for who, package in (("page", PAGE_PACKAGE), ("ime", ime.split("/")[0])):
            keep(f"stack-{who}.txt", f"for p in $(pidof {package} {package}:page); do debuggerd -j $p; done")
        keep("logcat-before.txt", "logcat -d -b all -v threadtime -t 4000")
        (folder / "screen.png").write_bytes(self.device.adb("exec-out", "screencap", "-p", check=False))
        tree = self.tree()
        (folder / "tree.xml").write_text(tree or "", encoding="utf-8")
        time.sleep(10)
        keep("logcat-after.txt", "logcat -d -b all -v threadtime -t 6000")
        # 点一次输入框，看能不能回来；回不来再重开一次页面
        self.sh("input tap 540 210")
        time.sleep(3)
        record["back_after_tap"] = self.reading(nonce)[1]["tree"]
        if not record["back_after_tap"]:
            record["back_after_reopen"] = self.reading_after_reopen()
        (folder / "record.json").write_text(json.dumps(record, ensure_ascii=False, indent=1), encoding="utf-8")

    def reading_after_reopen(self):
        nonce = self.open_page(False)
        time.sleep(3)
        return self.reading(nonce)[1]["tree"]

    # 一次

    def cycle(self, number, ime, auto, loaded, warm):
        closed = self.random.random() < 0.5
        if closed:
            self.sh("input keyevent KEYCODE_HOME")
            time.sleep(0.8)
        started = time.monotonic()
        nonce = self.open_page(auto)
        time.sleep(1.2)
        _, first = self.reading(nonce)
        record = {"n": number, "at": time.strftime("%H:%M:%S"), "ime": ime.split("/")[0], "auto": auto,
                  "load": loaded, "warm": warm, "from_closed": closed, "first": first}
        last = first
        for wait in CONFIRM_AFTER:
            if last["tree"] is True:
                break
            time.sleep(wait)
            _, last = self.reading(nonce)
        record["last"] = last
        if last["tree"] is None:
            outcome = "unmeasured"
        elif last["tree"]:
            outcome = "ok" if first["tree"] else "late"
        elif last["system"].get("mInputShown"):
            outcome = "missing"
        elif not last["page_focus"]:
            outcome = "no_page_focus"
        else:
            outcome = "not_requested"
        record["outcome"] = outcome
        record["seconds"] = round(time.monotonic() - started, 2)
        if outcome == "missing" and self.captures < MOST_CAPTURES:
            self.captures += 1
            self.capture(number, ime, nonce, record)
        self.log.write(json.dumps(record, ensure_ascii=False) + "\n")
        self.log.flush()
        self.tally[(record["ime"], auto, loaded, outcome)] += 1

    # 量具：键盘收起时必须读成没有

    def control(self, ime):
        self.choose(ime)
        nonce = self.open_page(False)
        time.sleep(30)
        shown = self.reading(nonce)[1]
        self.sh("input keyevent KEYCODE_BACK")
        time.sleep(3)
        hidden = self.reading(nonce)[1]
        # 只靠系统自动弹这一种开法在这台上弹不弹得出来，记下不当失败
        nonce = self.open_page(True)
        time.sleep(5)
        result = {"ime": ime, "shown": shown, "hidden": hidden, "auto_only": self.reading(nonce)[1]}
        if shown["tree"] is not True or hidden["tree"] is not False:
            self.save("control-failed.json", json.dumps(result, ensure_ascii=False, indent=1))
            raise SystemExit(f"the detector cannot tell shown from hidden: {result}")
        return result

    def run(self):
        if not self.device.become_root():
            raise SystemExit("adb root not available")
        driver.use_chinese(self.device)
        driver.settle(self.device)
        self.sh("svc power stayon true; settings put secure show_ime_with_hard_keyboard 1; "
                "input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard; logcat -G 16M")
        listed = self.sh("ime list -a -s").split()
        imes = []
        for package in self.args.ime:
            found = driver.keyboard_of(" ".join(listed), package)
            if not found:
                raise SystemExit(f"no keyboard of {package}; listed {listed}")
            imes.append(found)
        self.save("controls.json", json.dumps([self.control(ime) for ime in imes], ensure_ascii=False, indent=1))
        deadline = time.monotonic() + self.args.minutes * 60
        number = 0
        blocks = [(ime, auto, loaded) for ime in imes for auto in (True, False) for loaded in (True, False)]
        try:
            while time.monotonic() < deadline:
                self.random.shuffle(blocks)
                for ime, auto, loaded in blocks:
                    if time.monotonic() >= deadline:
                        break
                    self.load(False)
                    self.choose(ime)
                    self.load(loaded)
                    for index in range(BLOCK):
                        number += 1
                        try:
                            self.cycle(number, ime, auto, loaded, index < WARM)
                        except Exception as error:
                            self.tally[(ime.split("/")[0], auto, loaded, "script_error")] += 1
                            print(f"cycle {number}: {error!r}", flush=True)
                            self.device.adb("wait-for-device", check=False, timeout=120)
                    print(f"{number} cycles; {self.summary()['outcomes']}", flush=True)
        finally:
            self.load(False)
            self.save("summary.json", json.dumps(self.summary(), ensure_ascii=False, indent=1))

    def summary(self):
        outcomes = collections.Counter()
        for (_, _, _, outcome), count in self.tally.items():
            outcomes[outcome] += count
        return {"seed": self.args.seed, "outcomes": dict(outcomes),
                "cells": [{"ime": ime, "auto": auto, "load": loaded, "outcome": outcome, "count": count}
                          for (ime, auto, loaded, outcome), count in sorted(self.tally.items())]}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--ime", action="append", required=True, help="参加轮换的键盘的应用编号，可给多个")
    parser.add_argument("--minutes", type=float, required=True)
    parser.add_argument("--seed", type=int, default=0)
    parser.add_argument("--out", required=True)
    parser.add_argument("--adb", default="adb")
    parser.add_argument("-s", "--serial", default=os.environ.get("ANDROID_SERIAL"))
    args = parser.parse_args()
    driver.require_owned(args.serial, os.environ)
    Loop(args).run()


if __name__ == "__main__":
    main()
