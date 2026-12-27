"""系统说键盘显示了、屏幕上没有：按两次现场的方式复现。安卓 14，发布包装 arm64-v8a、经转译运行。

每轮：装旧版发布包、放回大档数据、覆盖装本仓的包 → 等够 8 秒 → 升级后第一次弹出并打字 →
  replace  打字后键盘开着，隔 0 到 55 秒直接重开页面（清掉任务重建），占多数
  kill     回桌面，杀掉键盘进程，隔 5 秒开页面
  turn     键盘开着转横屏看一次，转回竖屏再看一次
  screen   键盘开着熄屏，隔 5 或 30 秒点亮解锁后直接看一次，再重开页面看一次
  system   换成系统键盘做同样的重开，作对照
开页面后立刻取一次控件树（两次现场都是这样），再比系统记的与截图像素，通过的隔 1 秒再读一次。
系统说显示而截图里没有，就当场存两张隔 1 秒的截图、图层、输入法状态、键盘进程线程栈与 logcat。
开跑前每种键盘先验量具：弹出要读成有，收起要读成无。
"""
import argparse
import collections
import itertools
import random
import re
import struct
import time
import traceback

import loop
from loop import APP, Failed, driver

LATIN = "com.google.android.inputmethod.latin"

REPLACE_WAITS = (0, 0, 0, 0, 10, 10, 30, 55)
MOST_CAPTURES = 12
# 页面空白处与键盘差这么多才算一个不同的像素；下半屏超过这个比例不同就算键盘画出来了
PIXEL_DIFFERENCE = 10
DRAWN_SHARE = 0.05


def drawn_share(raw):
    """screencap 的原始输出里，下部键盘区与页面底色不同的像素比例。"""
    width, height = struct.unpack_from("<II", raw)
    pixels = memoryview(raw)[len(raw) - width * height * 4:]

    def at(x, y):
        start = (y * width + x) * 4
        return pixels[start], pixels[start + 1], pixels[start + 2]
    # 页面顶部、输入框右外侧的底色；横屏时键盘会盖过屏幕中部
    background = at(width - 8, int(height * 0.12))
    different = total = 0
    for y in range(int(height * 0.68), int(height * 0.93), 6):
        for x in range(4, width, 6):
            total += 1
            different += max(abs(a - b) for a, b in zip(at(x, y), background)) > PIXEL_DIFFERENCE
    return round(different / total, 3)


class Missing(loop.Loop):
    captures = 0
    keyboard = APP
    with_system = True

    def screen_share(self):
        return drawn_share(self.d.adb("exec-out", "screencap", check=False))

    def sense(self):
        dump = self.sh("dumpsys input_method")
        said = bool(re.search(r"\bmInputShown=true", dump)) and bool(re.search(r"\bmWindowVisible=true", dump))
        share = self.screen_share()
        return {"system": said, "share": share, "drawn": share > DRAWN_SHARE}

    def until_drawn(self, timeout):
        started = time.monotonic()
        while True:
            found = self.sense()
            found["seconds"] = round(time.monotonic() - started, 1)
            if (found["system"] and found["drawn"]) or found["seconds"] > timeout:
                return found
            time.sleep(0.5)

    def in_tree(self):
        nodes = self.nodes(package=self.keyboard)
        if self.keyboard != APP:
            return bool(nodes)
        return any(n.get("resource-id") == f"{APP}:id/toolbar" for n in nodes)

    def gauge(self):
        """当前键盘：竖屏与横屏下，弹出要读成有，收起要读成无。"""
        found = {}
        for turned in (0, 1):
            self.turn(turned)
            self.open_page()
            driver.wait_for("keyboard for the gauge", lambda: (self.state() or {}).get("imeVisible"), 120)
            time.sleep(3)
            shown = self.screen_share()
            self.sh("input keyevent KEYCODE_BACK")
            time.sleep(3)
            found["landscape" if turned else "portrait"] = (shown, self.screen_share())
            if not shown > DRAWN_SHARE > found["landscape" if turned else "portrait"][1]:
                self.shot(f"gauge-failed-{self.keyboard}-{turned}")
        self.turn(0)
        self.sh("input keyevent KEYCODE_HOME")
        good = all(shown > DRAWN_SHARE > hidden for shown, hidden in found.values())
        self.log(kind="gauge", keyboard=self.keyboard, good=good, **found)
        return good

    def turn(self, rotation):
        self.sh(f"settings put system accelerometer_rotation 0; settings put system user_rotation {rotation}")
        time.sleep(2)

    def pid(self):
        return (self.sh(f"pidof {self.keyboard}").split() or [""])[0]

    def capture(self, name):
        self.shot(f"{name}-a")
        time.sleep(1)
        self.shot(f"{name}-b")
        pid = self.pid()
        commands = [("layers", "dumpsys SurfaceFlinger --list"), ("surfaceflinger", "dumpsys SurfaceFlinger"),
                    ("stacks", f"debuggerd -j {pid}" if pid else "echo no process"),
                    ("threads", f"ps -T -p {pid} -o TID,STAT,TIME,CMD" if pid else "echo no process"),
                    ("input_method", "dumpsys input_method"), ("windows", "dumpsys window windows"),
                    ("insets", "dumpsys window insets"), ("gfxinfo", f"dumpsys gfxinfo {self.keyboard} framestats"),
                    ("meminfo", f"dumpsys meminfo {self.keyboard}"), ("logcat", "logcat -d -b all")]
        for suffix, command in commands:
            try:
                text = self.sh(command)
            except Exception as error:  # 一样取不到不影响其余的
                text = repr(error)
            (self.out / f"{name}.{suffix}.txt").write_text(text, encoding="utf-8", errors="replace")
        return pid

    def check(self, condition, number, step, **extra):
        """页面已经在了，量一次；通过的隔 1 秒再读一次。"""
        name = f"r{number:02}-{step:02}-{condition}"
        # 两次现场都是开完页面立刻取控件树
        early = self.in_tree()
        found = self.until_drawn(6)
        if found["system"] and not found["drawn"]:
            found = self.until_drawn(4)
        elif found["system"]:
            time.sleep(1)
            found = dict(self.sense(), seconds=found["seconds"])
        record = {"kind": "open", "condition": condition, "round": number, "step": step,
                  "version": self.args.version, **extra, **found, "tree_at_once": early}
        record["mismatch"] = found["system"] and not found["drawn"]
        record["ok"] = found["system"] and found["drawn"]
        if not record["ok"]:
            if self.captures < MOST_CAPTURES:
                self.captures += 1
                record["pid"] = self.capture(name)
            record["tree_later"] = self.in_tree()
            record["after_30s"] = self.until_drawn(30)
            self.open_page()
            record["after_reopen"] = self.until_drawn(8)
        self.log(**record)
        return record["ok"]

    def replace(self, number, step, condition, wait):
        """键盘开着，隔一阵直接重开页面。"""
        time.sleep(wait)
        before = self.sense()
        idle = before["system"] and not before["drawn"]
        if idle and self.captures < MOST_CAPTURES:
            self.captures += 1
            self.capture(f"r{number:02}-{step:02}-{condition}-idle")
        self.open_page()
        return self.check(condition, number, step, wait=wait, mismatch_idle=idle)

    def upgrade_round(self, number):
        self.keyboard = APP
        self.turn(0)
        self.restore("large")
        self.sh("logcat -b all -c")
        self.install(self.new, "-r", "--abi", "arm64-v8a")
        abi = re.search(r"primaryCpuAbi=(\S+)", self.sh(f"dumpsys package {APP}"))
        if not abi or abi.group(1) != "arm64-v8a":
            raise Failed(f"the new package is not running translated: {abi and abi.group(1)}")
        # 系统在旧键盘进程结束约 3 秒内不会重绑键盘服务，立刻开输入框键盘会弹不出来；那是另一条
        time.sleep(8)
        steps = itertools.count()
        self.open_page()
        self.check("first", number, next(steps))
        for wait in random.sample(REPLACE_WAITS, len(REPLACE_WAITS)):
            self.log(kind="typed", round=number, **self.type_first("ni"))
            self.replace(number, next(steps), "replace", wait)

        def killed():
            self.sh("input keyevent KEYCODE_HOME")
            pid = self.pid()
            if pid:
                self.sh(f"kill -9 {pid}")
            time.sleep(5)
            self.open_page()
            self.check("kill", number, next(steps), killed=pid)

        def turned():
            self.turn(1)
            self.check("turn", number, next(steps), to="landscape")
            self.turn(0)
            self.check("turn", number, next(steps), to="portrait")

        def screen():
            wait = random.choice((5, 30))
            self.sh("input keyevent KEYCODE_SLEEP")
            time.sleep(wait)
            self.sh("input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard")
            time.sleep(2)
            # 解锁后系统没把键盘带回来是正常的另一回事：点一下输入框，再看它画没画出来
            restored = self.sense()["system"]
            if not restored:
                self.tap_field(self.field_box())
            self.check("screen", number, next(steps), wait=wait, restored_by_itself=restored)
            self.open_page()
            self.check("screen-reopen", number, next(steps), wait=wait)

        for action in random.sample((killed, turned, screen) * 2, 6):
            action()
        if not self.with_system:
            return
        ime = driver.keyboard_of(self.sh("ime list -a -s"), LATIN)
        self.sh(f"ime enable {ime}; ime set {ime}")
        self.keyboard = LATIN
        time.sleep(5)
        self.open_page()
        self.check("system-first", number, next(steps))
        for wait in (0, 0, 10, 30):
            self.replace(number, next(steps), "system-replace", wait)

    def run(self):
        if not self.d.become_root():
            raise SystemExit("adb root not available")
        driver.use_chinese(self.d)
        driver.settle(self.d)
        self.sh("svc power stayon true; settings put system screen_off_timeout 1800000; "
                "settings put secure show_ime_with_hard_keyboard 1; logcat -G 16M")
        self.log(kind="device", api=self.sh("getprop ro.build.version.sdk"),
                 abis=self.sh("getprop ro.product.cpu.abilist"), image=self.sh("getprop ro.build.fingerprint"))
        self.old = self.sign(self.args.old, "old.apk")
        self.new = self.sign(self.args.new, "new.apk")
        self.install(str(loop.Path(self.args.page).resolve()), "-r", "-t")
        self.seed("large")
        self.restore("large")
        if not self.gauge():
            raise SystemExit("BAD gauge: the screenshot check cannot tell shown from hidden on the old keyboard")
        self.install(self.new, "-r", "--abi", "arm64-v8a")
        time.sleep(8)
        if not self.gauge():
            raise SystemExit("BAD gauge: the screenshot check cannot tell shown from hidden on the new keyboard")
        ime = driver.keyboard_of(self.sh("ime list -a -s"), LATIN)
        self.sh(f"ime enable {ime}; ime set {ime}")
        self.keyboard = LATIN
        time.sleep(5)
        self.with_system = self.gauge()
        if not self.with_system:
            print("BAD gauge: the screenshot check cannot tell the system keyboard apart; it is left out", flush=True)
        deadline = time.monotonic() + self.args.minutes * 60
        errors = number = 0
        while time.monotonic() < deadline:
            try:
                self.upgrade_round(number)
            except Exception as error:
                traceback.print_exc()
                errors += 1
                self.log(kind="script-error", round=number, error=repr(error)[:500])
                try:
                    if errors < 4:
                        self.capture(f"error-{number:02}")
                except Exception:
                    traceback.print_exc()
                self.d.adb("wait-for-device", check=False, timeout=120)
            number += 1
        opens = [r for r in self.records if r["kind"] == "open"]
        groups = collections.defaultdict(list)
        for record in opens:
            groups[record["condition"]].append(record)
        for condition, group in sorted(groups.items()):
            mismatch = sum(r["mismatch"] for r in group)
            idle = sum(r.get("mismatch_idle", False) for r in group)
            other = sum(not r["ok"] and not r["mismatch"] for r in group)
            print(("BAD " if mismatch or idle or other else "ok ") + f"{condition}: said shown but not drawn "
                  f"{mismatch}/{len(group)}, same while idle {idle}, not said shown {other}", flush=True)
        if errors or not opens or not self.with_system or any(not r["ok"] or r.get("mismatch_idle") for r in opens):
            raise SystemExit(f"BAD total: {sum(not r['ok'] for r in opens)} bad opens, {errors} script errors")
        print(f"ok total: {len(opens)} opens", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--version", required=True)
    parser.add_argument("--old", required=True)
    parser.add_argument("--new", required=True)
    parser.add_argument("--page", required=True)
    parser.add_argument("--out", required=True)
    parser.add_argument("--large", type=int, default=30000)
    parser.add_argument("--minutes", type=float, default=60)
    parser.add_argument("--adb", default="adb")
    parser.add_argument("-s", "--serial", default=loop.os.environ.get("ANDROID_SERIAL"))
    args = parser.parse_args()
    driver.require_owned(args.serial, loop.os.environ)
    Missing(args).run()


if __name__ == "__main__":
    main()
