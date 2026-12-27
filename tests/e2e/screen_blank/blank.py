"""键盘开着熄屏再点亮，屏幕上还有没有键盘。只在 emulator.sh 起的模拟器上跑，一台只量一种键盘。

每次：另一个应用的测试页开着输入框、键盘已画出 → 熄屏 1／5／30 秒 → 点亮：直接收掉锁屏（dismiss）、
上滑解锁（swipe）、或没有锁屏（none）→ 系统没把键盘带回来就点一下输入框 → 比系统记的与截图像素。
判为「空白」：系统说键盘已显示，截图里没有。空白时先存窗口、输入法、SurfaceFlinger、全部日志缓冲区与
线程栈，再依次试：点输入框、返回键收起再点、回桌面再回来、再熄屏点亮一次，记第一个画出键盘的。
开跑前验量具：弹出要读成有，收起要读成无。判法见 judge.py。
"""
import argparse
import itertools
import json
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
MODES = ("dismiss", "swipe", "none")
MOST_CAPTURES = 8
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
        self.captures = 0
        self.field = None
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
        if self.field is None:
            out = self.sh("uiautomator dump /sdcard/e2e.xml >/dev/null 2>&1; cat /sdcard/e2e.xml")
            for node in ET.fromstring(out[out.index("<?xml"):]).iter("node"):
                if "EditText" in (node.get("class") or ""):
                    self.field = driver._bounds(node)
                    break
        x0, y0, x1, y1 = self.field
        self.sh(f"input tap {(x0 + x1) // 2} {(y0 + y1) // 2}")

    def sleep_and_wake(self, wait, mode):
        self.sh("input keyevent KEYCODE_SLEEP")
        time.sleep(wait)
        self.sh("input keyevent KEYCODE_WAKEUP")
        time.sleep(1.5)
        lock_screen = self.keyguard()
        if mode == "dismiss":
            self.sh("wm dismiss-keyguard")
        elif mode == "swipe":
            self.sh("input swipe 540 1900 540 300 250")
        time.sleep(1.5)
        return lock_screen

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
        driver.wait_for("keyboard for the gauge", self.ready, 180)
        time.sleep(2)
        shown = self.sense()["share"]
        self.sh("input keyevent KEYCODE_BACK")
        time.sleep(3)
        hidden = self.sense()["share"]
        good = shown > DRAWN_SHARE > hidden
        self.log(kind="gauge", keyboard=self.args.keyboard, good=good, shown=shown, hidden=hidden)
        if not good:
            (self.out / "gauge.png").write_bytes(self.d.adb("exec-out", "screencap", "-p", check=False))
            raise SystemExit("BAD gauge: the screenshot check cannot tell shown from hidden")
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

    def capture(self, name):
        (self.out / f"{name}.png").write_bytes(self.d.adb("exec-out", "screencap", "-p", check=False))
        pid = (self.sh(f"pidof {self.package}").split() or [""])[0]
        for suffix, command in (("window", "dumpsys window"), ("input_method", "dumpsys input_method"),
                                ("surfaceflinger", "dumpsys SurfaceFlinger"), ("logcat", "logcat -d -b all"),
                                ("stacks", f"debuggerd -j {pid}" if pid else "echo no process")):
            try:
                text = self.sh(command)
            except Exception as error:  # 一样取不到不影响其余的
                text = repr(error)
            (self.out / f"{name}.{suffix}.txt").write_text(text, encoding="utf-8", errors="replace")

    def recover(self):
        def back_and_tap():
            self.sh("input keyevent KEYCODE_BACK")
            time.sleep(2)
            self.tap_field()

        def home_and_return():
            self.sh("input keyevent KEYCODE_HOME")
            time.sleep(2)
            self.open_page("0x10000000")

        def sleep_again():
            self.sleep_and_wake(3, "dismiss")

        for name, action in (("tap", self.tap_field), ("back-and-tap", back_and_tap),
                             ("home-and-return", home_and_return), ("sleep-again", sleep_again)):
            action()
            time.sleep(2)
            found = self.until_drawn(6)
            if found["system"] and found["drawn"]:
                return name
        return None

    def attempt(self, number, wait, mode):
        self.sh(f"locksettings set-disabled {'true' if mode == 'none' else 'false'}")
        if not self.ready():
            self.log(kind="not-ready", number=number)
            return
        time.sleep(2)
        self.sh("logcat -b all -c")
        lock_screen = self.sleep_and_wake(wait, mode)
        restored = self.sense()["system"]
        still_locked = self.keyguard()
        if not restored and not still_locked:
            self.tap_field()
        found = self.until_drawn(8)
        record = {"kind": "wake", "number": number, "wait": wait, "mode": mode, "lock_screen": lock_screen,
                  "still_locked": still_locked, "restored_by_itself": restored, **found}
        record["blank"] = not still_locked and found["system"] and not found["drawn"]
        record["not_shown"] = not still_locked and not found["system"]
        if record["blank"] or record["not_shown"]:
            if self.captures < MOST_CAPTURES:
                self.captures += 1
                self.capture(f"a{number:04}")
            record["after_30s"] = self.until_drawn(20)
            if not (record["after_30s"]["system"] and record["after_30s"]["drawn"]):
                record["recovered_by"] = self.recover()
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
        ime = driver.wait_for("the keyboard listed",
                              lambda: driver.keyboard_of(self.sh("ime list -a -s"), self.package), 120)
        self.sh(f"ime enable {ime}; ime set {ime}")
        abi = re.search(r"primaryCpuAbi=(\S+)", self.sh(f"dumpsys package {self.package}"))
        # 系统键盘的 ABI 随镜像，分组按这一台属于哪一套
        self.log(kind="device", keyboard=self.args.keyboard, abi=self.args.abi, package_abi=abi and abi.group(1),
                 api=self.sh("getprop ro.build.version.sdk"), image=self.sh("getprop ro.build.fingerprint"))
        time.sleep(8)
        self.sh("locksettings set-disabled false")
        self.gauge()
        deadline = time.monotonic() + self.args.minutes * 60
        errors = 0
        plan = itertools.cycle(itertools.product(WAITS, MODES))
        for number, (wait, mode) in enumerate(plan):
            if time.monotonic() > deadline or errors > 20:
                break
            try:
                self.attempt(number, wait, mode)
            except Exception as error:  # 单次出错记下，继续下一次
                traceback.print_exc()
                errors += 1
                self.log(kind="script-error", number=number, error=repr(error)[:400])
                self.d.adb("wait-for-device", check=False, timeout=120)
        rows = [json.loads(line) for line in (self.out / "cycles.jsonl").read_text(encoding="utf-8").splitlines()]
        wakes = [r for r in rows if r["kind"] == "wake"]
        blank = sum(r["blank"] for r in wakes)
        missing = sum(r["not_shown"] for r in wakes)
        locked = sum(r["still_locked"] for r in wakes)
        ok = wakes and not blank and not missing and errors <= 20
        print(f"{'ok' if ok else 'BAD'} {self.args.keyboard}: blank {blank}/{len(wakes) - locked}, not shown "
              f"{missing}, still locked {locked}, script errors {errors}", flush=True)
        if not ok:
            raise SystemExit(1)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--keyboard", choices=("new", "old", "system"), required=True)
    parser.add_argument("--abi", choices=("arm64-v8a", "x86_64"), required=True)
    parser.add_argument("--apk")
    parser.add_argument("--page", required=True)
    parser.add_argument("--out", required=True)
    parser.add_argument("--minutes", type=float, default=60)
    parser.add_argument("--adb", default="adb")
    parser.add_argument("-s", "--serial", default=driver.os.environ.get("ANDROID_SERIAL"))
    args = parser.parse_args()
    driver.require_owned(args.serial, driver.os.environ)
    Blank(args).run()


if __name__ == "__main__":
    main()
