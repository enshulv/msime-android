"""键盘开着转横屏：系统说键盘显示了，屏幕上有没有。页面与键盘同一进程。

每次：结束本应用进程 → 开页面等键盘弹出 → 转横屏 → 比系统记的与截图像素。没画出来时先存图层、窗口、
线程栈与 logcat，再依次试用户会做的动作，记第一个让键盘画出来的。开跑前验量具：弹出读成有，收起读成无。
"""
import argparse
import struct
import time

import common
import stuck

MOST_CAPTURES = 6


def drawn_share(raw):
    """下部键盘区与页面底色不同的像素比例。左右各让开 200：横屏的刘海黑边与导航栏在那里。"""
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


class Rotate(stuck.Stuck):
    captures = 0

    def turn(self, rotation):
        self.d.shell(f"settings put system accelerometer_rotation 0; settings put system user_rotation {rotation}")

    def share(self):
        return drawn_share(self.d.adb("exec-out", "screencap", check=False))

    def drawn(self, timeout):
        started = time.monotonic()
        while True:
            said, _ = self.status()
            share = self.share()
            if (said and share > 0.05) or time.monotonic() - started > timeout:
                return {"system": said, "share": share, "drawn": share > 0.05, "window": dict(self.flags)}
            time.sleep(0.5)

    def start(self):
        self.d.shell("input keyevent KEYCODE_HOME")
        self.turn(0)
        self.d.shell(f"am force-stop {self.package}")
        self.select()
        self.d.shell("logcat -c", check=False)
        time.sleep(1)
        self.open("self-auto")
        if self.up(30) is None:
            raise RuntimeError("the keyboard never came up in portrait")
        time.sleep(3)

    def gauge(self):
        for rotation in (0, 1):
            self.start()
            self.turn(rotation)
            time.sleep(5)
            shown = self.share()
            self.d.shell("input keyevent KEYCODE_BACK")
            time.sleep(3)
            hidden = self.share()
            good = shown > 0.05 > hidden
            self.run.log(kind="gauge", rotation=rotation, shown=shown, hidden=hidden, good=good)
            if not good:
                self.evidence(f"gauge-{rotation}")
                raise SystemExit("BAD gauge: the screenshot check cannot tell shown from hidden")

    def capture(self, name):
        self.evidence(name)
        pid = (self.d.shell(f"pidof {self.package}", check=False).split() or [""])[0]
        self.run.save(f"{name}.surfaceflinger.txt", self.d.shell("dumpsys SurfaceFlinger", check=False))
        self.run.save(f"{name}.insets.txt", self.d.shell("dumpsys window insets", check=False))
        self.run.save(f"{name}.stacks.txt", self.d.shell(f"debuggerd -j {pid}", check=False))

    def actions(self):
        def tap():
            self.tap_field()

        def back_and_tap():
            self.d.shell("input keyevent KEYCODE_BACK")
            time.sleep(2)
            self.tap_field()

        def home():
            self.d.shell("input keyevent KEYCODE_HOME")
            time.sleep(2)
            self.back_to("self-auto")

        def lock():
            self.d.shell("input keyevent KEYCODE_SLEEP")
            time.sleep(3)
            self.d.shell("input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard")

        def reopen():
            self.open("self-auto")

        return (("tap", tap), ("back-and-tap", back_and_tap), ("home-and-return", home), ("lock", lock),
                ("reopen", reopen))

    def attempt(self, number):
        self.start()
        self.turn(1)
        time.sleep(3)
        found = self.drawn(8)
        record = {"scene": "rotate", "label": str(number), **found, "ok": found["system"] and found["drawn"]}
        if not record["ok"]:
            if self.captures < MOST_CAPTURES:
                self.captures += 1
                self.capture(f"rotate-{number}")
            record["after_30s"] = self.drawn(30)
            if not (record["after_30s"]["system"] and record["after_30s"]["drawn"]):
                for name, action in self.actions():
                    action()
                    time.sleep(2)
                    again = self.drawn(6)
                    if again["system"] and again["drawn"]:
                        record["recovered_by"] = name
                        break
        self.run.log(**record)
        return record


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--out", required=True)
    parser.add_argument("--apk", required=True)
    parser.add_argument("--minutes", type=float, default=45)
    args = parser.parse_args()
    run = common.Run(args.out, {})
    run.session.reset()
    run.log(api=run.api, image=run.d.shell("getprop ro.build.fingerprint").strip())
    if not run.d.become_root():
        raise SystemExit("adb root not available")
    rotate = Rotate(run, "ours", args.apk)
    run.d.shell("svc power stayon true; settings put system screen_off_timeout 1800000", check=False)
    rotate.gauge()
    tried = blank = 0
    deadline = time.monotonic() + args.minutes * 60
    number = 0
    while time.monotonic() < deadline:
        try:
            record = rotate.attempt(number)
            tried += 1
            blank += not record["ok"]
        except Exception as error:  # 单次出错记下，继续下一次
            run.failure(f"rotate-{number}", error)
        number += 1
    print(("BAD" if blank else "ok") + f" rotate: said shown but not drawn, or not shown, {blank}/{tried}", flush=True)
    rotate.turn(0)
    run.finish()


if __name__ == "__main__":
    main()
