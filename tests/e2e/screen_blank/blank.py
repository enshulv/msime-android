"""键盘开着熄屏点亮（没有锁屏）或转横屏，屏幕上还有没有键盘。只在 emulator.sh 起的模拟器上跑，一台只量一种键盘。

每次：另一个应用的测试页开着输入框、键盘已画出 → 熄屏 1／5／30 秒再点亮（sleep），或转成横屏（rotate）→
系统没把键盘带回来就点一下输入框 → 比系统记的与截图像素。
判为「空白」：系统说键盘已显示，截图里没有。分两种：窗口管理器记为隐藏的是 A；记为可见的是 B。
B 不急着恢复：先存整屏截图、SurfaceFlinger、图层事务记录、窗口与插入区、页面与输入法的 dump、gfxinfo、
线程栈、日志；等 30 秒再存一次日志；然后先点输入框，再逐个试别的动作，起点逐次轮换。判法见 judge.py。
"""
import argparse
import itertools
import json
import os
import re
import struct
import sys
import time
import traceback
import uuid
import xml.etree.ElementTree as ET
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import driver  # noqa: E402

LATIN = "com.google.android.inputmethod.latin"
RELEASE = "app.msime.android"
WAITS = (1, 5, 30)
MOST_A, MOST_B = 2, 12
TRACE = "/data/misc/wmtrace/transactions_trace.winscope"
DRAWN_SHARE = 0.05


def drawn_share(raw):
    """下部键盘区与页面底色不同的像素比例。左右各让开 200：有的模拟器在边上画刘海黑边。"""
    width, height = struct.unpack_from("<II", raw)
    pixels = memoryview(raw)[len(raw) - width * height * 4:]

    def at(x, y):
        start = (y * width + x) * 4
        return pixels[start], pixels[start + 1], pixels[start + 2]
    background = at(width // 2, int(height * 0.12))
    different = total = 0
    for y in range(int(height * 0.68), int(height * 0.93), 6):
        for x in range(200, width - 200, 6):
            total += 1
            different += max(abs(a - b) for a, b in zip(at(x, y), background)) > 10
    return round(different / total, 3)


class Blank:
    def __init__(self, args):
        self.args = args
        self.out = Path(args.out).resolve()
        self.out.mkdir(parents=True, exist_ok=True)
        self.d = driver.Device(args.adb, args.serial)
        self.captures = {"A": 0, "B": 0}
        self.seen_b = 0
        self.ime = None
        self.package = LATIN if args.keyboard == "system" else RELEASE

    def sh(self, command):
        return self.d.shell(command, check=False).strip()

    def log(self, **record):
        line = json.dumps(record, ensure_ascii=False)
        print(line, flush=True)
        with open(self.out / "cycles.jsonl", "a", encoding="utf-8") as f:
            f.write(line + "\n")

    def open_page(self, flags="0x10008000"):
        self.sh(f"am start -W -f {flags} -n {driver.PAGE} --es field text --es nonce {uuid.uuid4().hex[:8]}")

    def keyguard(self):
        return "mKeyguardShowing=true" in self.sh("dumpsys activity activities | grep mKeyguardShowing")

    def sense(self):
        dump = self.sh("dumpsys input_method")
        said = bool(re.search(r"\bmInputShown=true", dump)) and bool(re.search(r"\bmWindowVisible=true", dump))
        share = drawn_share(self.d.adb("exec-out", "screencap", check=False))
        hidden = "mPolicyVisibility=false" in self.sh("dumpsys window InputMethod")
        return {"system": said, "share": share, "drawn": share > DRAWN_SHARE, "wm_hidden": hidden}

    def until_drawn(self, timeout):
        started = time.monotonic()
        while True:
            found = self.sense()
            if found["system"] and found["drawn"] or time.monotonic() - started > timeout:
                found["seconds"] = round(time.monotonic() - started, 1)
                return found
            time.sleep(0.5)

    def tap_field(self):
        """点输入框。横竖屏与页面重建后位置不同，每次现取；取不到界面树或屏上没有输入框就不点。"""
        out = self.sh("uiautomator dump /sdcard/e2e.xml >/dev/null 2>&1; cat /sdcard/e2e.xml; rm /sdcard/e2e.xml")
        start = out.find("<?xml")
        for node in ET.fromstring(out[start:]).iter("node") if start >= 0 else ():
            if "EditText" in (node.get("class") or ""):
                x0, y0, x1, y1 = driver._bounds(node)
                self.sh(f"input tap {(x0 + x1) // 2} {(y0 + y1) // 2}")
                return

    def sleep_and_wake(self, wait):
        self.sh("input keyevent KEYCODE_SLEEP")
        time.sleep(wait)
        self.sh("input keyevent KEYCODE_WAKEUP")
        time.sleep(3)

    def ready(self):
        """页面开着、键盘画出来了；开不出来就从桌面再来一次。"""
        for _ in range(2):
            self.open_page()
            found = self.until_drawn(20)
            if found["system"] and found["drawn"]:
                return True
            self.sh("input keyevent KEYCODE_HOME")
            time.sleep(3)
        return False

    def gauge(self):
        for rotation in (0, 1) if self.args.action == "rotate" else (0,):
            self.turn(0)
            driver.wait_for("keyboard for the gauge", self.ready, 180)
            self.turn(rotation)
            time.sleep(5)
            shown = self.sense()["share"]
            self.sh("input keyevent KEYCODE_BACK")
            time.sleep(3)
            hidden = self.sense()["share"]
            good = shown > DRAWN_SHARE > hidden
            self.log(kind="gauge", keyboard=self.args.keyboard, rotation=rotation, good=good, shown=shown,
                     hidden=hidden)
            if not good:
                (self.out / "gauge.png").write_bytes(self.d.adb("exec-out", "screencap", "-p", check=False))
                raise SystemExit("BAD gauge: the screenshot check cannot tell shown from hidden")
        self.turn(0)
        # 锁屏读数的量具：熄屏点亮后要读成有锁屏，收掉后要读成没有
        self.sh("input keyevent KEYCODE_SLEEP")
        time.sleep(3)
        self.sh("input keyevent KEYCODE_WAKEUP")
        time.sleep(2)
        locked = self.keyguard()
        self.sh("wm dismiss-keyguard")
        time.sleep(3)
        unlocked = not self.keyguard()
        self.log(kind="gauge-keyguard", locked_read=locked, unlocked_read=unlocked)
        if not (locked and unlocked):
            raise SystemExit("BAD gauge: the lock screen reading is wrong")

    def save(self, name, text):
        (self.out / name).write_text(text, encoding="utf-8", errors="replace")

    def layers(self, text):
        """输入法那几层在 SurfaceFlinger 里的标志（bit0 是隐藏）与缓冲区。"""
        found = {}
        for match in re.finditer(r"^\+ Layer \(([^\n]*)\) uid=\d+\n(.*?)(?=^\+ Layer|\Z)", text, re.M | re.S):
            name, body = match[1], match[2]
            if "InputMethod" not in name:
                continue
            kind = "leash" if "animation-leash" in name else "buffer" if name.startswith("InputMethod#") else "window"
            flags = re.search(r"flags=0x(\w+)", body)
            buffer = re.search(r"activeBuffer=\[\s*(\d+)x\s*(\d+)", body)
            found[kind] = {"hidden": bool(flags and int(flags[1], 16) & 1),
                           "buffer": buffer and [int(buffer[1]), int(buffer[2])]}
        return found

    def capture(self, name):
        """返回输入法几层的读数。顺序：先是会随时间变的。"""
        (self.out / f"{name}.png").write_bytes(self.d.adb("exec-out", "screencap", "-p", check=False))
        surfaceflinger = self.sh("dumpsys SurfaceFlinger")
        self.save(f"{name}.surfaceflinger.txt", surfaceflinger)
        # 图层事务记录里带着每笔改动是哪个进程提交的；写完缓冲区会缩回去，再调大
        self.sh("service call SurfaceFlinger 1041 i32 0")
        (self.out / f"{name}.transactions.winscope").write_bytes(self.d.adb("exec-out", f"cat {TRACE}", check=False))
        self.sh("service call SurfaceFlinger 1041 i32 1")
        pid = (self.sh(f"pidof {self.package}").split() or [""])[0]
        for suffix, command in (("window", "dumpsys window"), ("input_method", "dumpsys input_method"),
                                ("page", f"dumpsys activity {driver.PAGE}"),
                                ("service", f"dumpsys activity service {self.ime}"),
                                ("gfxinfo", f"dumpsys gfxinfo {self.package} framestats"),
                                ("layers", "dumpsys SurfaceFlinger --list"),
                                ("logcat", "logcat -d -b all -v threadtime"),
                                ("stacks", f"debuggerd -j {pid}" if pid else "echo no process")):
            try:
                text = self.sh(command)
            except Exception as error:  # 一样取不到不影响其余的
                text = repr(error)
            self.save(f"{name}.{suffix}.txt", text)
        return self.layers(surfaceflinger)

    def recover(self, turn):
        """先点输入框；不行再逐个试别的，起点按 turn 轮换。返回 (管用的动作, 试过而没用的)。"""
        def back_and_tap():
            self.sh("input keyevent KEYCODE_BACK")
            time.sleep(2)
            self.tap_field()

        def home_and_return():
            self.sh("input keyevent KEYCODE_HOME")
            time.sleep(2)
            self.open_page("0x10000000")

        def sleep_again():
            self.sleep_and_wake(3)
            self.sh("wm dismiss-keyguard")
            time.sleep(2)

        def rotate_and_back():
            now = self.sh("settings get system user_rotation")
            self.turn(0 if now == "1" else 1)
            time.sleep(3)
            self.turn(1 if now == "1" else 0)

        def switch_and_back():
            other = driver.keyboard_of(self.sh("ime list -a -s"), LATIN if self.package != LATIN else driver.PACKAGE)
            if other:
                self.sh(f"ime enable {other}; ime set {other}")
                time.sleep(3)
                self.sh(f"ime set {self.ime}")

        others = [("back-and-tap", back_and_tap), ("home-and-return", home_and_return), ("sleep-again", sleep_again),
                  ("rotate-and-back", rotate_and_back), ("switch-and-back", switch_and_back),
                  ("reopen-page", self.open_page)]
        start = turn % len(others)
        failed = []
        for name, action in [("tap", self.tap_field)] + others[start:] + others[:start]:
            action()
            time.sleep(2)
            found = self.until_drawn(6)
            if found["system"] and found["drawn"]:
                return name, failed
            failed.append(name)
        return None, failed

    def turn(self, rotation):
        self.sh(f"settings put system accelerometer_rotation 0; settings put system user_rotation {rotation}")

    def attempt(self, number, wait):
        self.turn(0)
        if self.args.action == "sleep":
            self.sh("locksettings set-disabled true")
        # 转屏时一半的次数让键盘进程从头起
        fresh = self.args.action == "rotate" and number % 2 == 1
        if fresh:
            self.sh(f"am force-stop {self.package}; ime enable {self.ime}; ime set {self.ime}")
        if not self.ready():
            self.log(kind="not-ready", number=number)
            return
        time.sleep(2)
        self.sh("logcat -b all -c")
        if self.args.action == "sleep":
            self.sleep_and_wake(wait)
        else:
            time.sleep(wait)
            self.turn(1)
            time.sleep(3)
        restored = self.sense()["system"]
        still_locked = self.keyguard()
        if not restored and not still_locked:
            self.tap_field()
        found = self.until_drawn(8)
        record = {"kind": "try", "action": self.args.action, "number": number, "wait": wait, "fresh": fresh,
                  "still_locked": still_locked, "restored_by_itself": restored, **found}
        blank = not still_locked and found["system"] and not found["drawn"]
        record["signature"] = ("A" if found["wm_hidden"] else "B") if blank else None
        record["not_shown"] = not still_locked and not found["system"]
        if record["signature"] or record["not_shown"]:
            kind = record["signature"]
            name = f"{kind or 'N'}{number:04}"
            if kind and self.captures[kind] < (MOST_A if kind == "A" else MOST_B):
                self.captures[kind] += 1
                record["layers"] = self.capture(name)
                record["trace_bytes"] = (self.out / f"{name}.transactions.winscope").stat().st_size
            record["after_30s"] = self.until_drawn(30)
            if kind == "B":
                self.save(f"{name}.logcat-after.txt", self.sh("logcat -d -b all -v threadtime"))
            if not (record["after_30s"]["system"] and record["after_30s"]["drawn"]):
                record["recovered_by"], record["did_not_help"] = self.recover(self.seen_b)
            self.seen_b += kind == "B"
        self.log(**record)

    def run(self):
        if not self.d.become_root():
            raise SystemExit("adb root not available")
        driver.use_chinese(self.d)
        driver.settle(self.d)
        self.sh("settings put system screen_off_timeout 1800000; settings put secure show_ime_with_hard_keyboard 1; "
                "logcat -G 16M")
        flags = ["--no-incremental", "-r", "-t"]
        self.d.adb("install", *flags, str(Path(self.args.page).resolve()), timeout=600)
        if self.args.keyboard != "system":
            abi = ["--abi", "arm64-v8a"] if self.args.abi == "arm64-v8a" else []
            self.d.adb("install", *flags, *abi, str(Path(self.args.apk).resolve()), timeout=600)
        self.ime = ime = driver.wait_for("the keyboard listed",
                              lambda: driver.keyboard_of(self.sh("ime list -a -s"), self.package), 120)
        self.sh(f"ime enable {ime}; ime set {ime}")
        abi = re.search(r"primaryCpuAbi=(\S+)", self.sh(f"dumpsys package {self.package}"))
        # 系统键盘的 ABI 随镜像，分组按这一台属于哪一套
        self.log(kind="device", keyboard=self.args.keyboard, action=self.args.action, abi=self.args.abi, package_abi=abi and abi.group(1),
                 api=self.sh("getprop ro.build.version.sdk"), image=self.sh("getprop ro.build.fingerprint"))
        time.sleep(8)
        self.sh("locksettings set-disabled false")
        self.gauge()
        self.sh("service call SurfaceFlinger 1041 i32 1")
        deadline = time.monotonic() + self.args.minutes * 60
        errors = 0
        for number, wait in enumerate(itertools.cycle(WAITS)):
            if time.monotonic() > deadline or errors > 20:
                break
            try:
                self.attempt(number, wait)
            except Exception as error:  # 单次出错记下，继续下一次
                traceback.print_exc()
                errors += 1
                self.log(kind="script-error", number=number, error=repr(error)[:400])
                self.d.adb("wait-for-device", check=False, timeout=120)
        self.turn(0)
        rows = [json.loads(line) for line in (self.out / "cycles.jsonl").read_text(encoding="utf-8").splitlines()]
        tries = [r for r in rows if r["kind"] == "try" and not r["still_locked"]]
        count = {kind: sum(r["signature"] == kind for r in tries) for kind in ("A", "B")}
        missing = sum(r["not_shown"] for r in tries)
        ok = tries and not count["A"] and not count["B"] and not missing and errors <= 20
        print(f"{'ok' if ok else 'BAD'} {self.args.keyboard} {self.args.action}: blank A {count['A']}, B {count['B']} "
              f"of {len(tries)}, not shown {missing}, script errors {errors}", flush=True)
        if not ok:
            raise SystemExit(1)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--keyboard", choices=("new", "old", "system"), required=True)
    parser.add_argument("--action", choices=("sleep", "rotate"), required=True)
    parser.add_argument("--abi", choices=("arm64-v8a", "x86_64"), required=True)
    parser.add_argument("--apk")
    parser.add_argument("--page", required=True)
    parser.add_argument("--out", required=True)
    parser.add_argument("--minutes", type=float, default=65)
    parser.add_argument("--adb", default="adb")
    parser.add_argument("-s", "--serial", default=os.environ.get("ANDROID_SERIAL"))
    args = parser.parse_args()
    driver.require_owned(args.serial, os.environ)
    Blank(args).run()


if __name__ == "__main__":
    main()
