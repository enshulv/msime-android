"""系统说键盘显示了、屏幕上没有：真旧包升级后打一次字，离开页面，隔一阵再开，逐次对照。

每台每轮：装旧版发布包、放回大档数据、覆盖装本仓的包 → 等够 8 秒 → 第一次弹出并打字 →
依次等 10、30、55、90 秒（次序每轮轮换）再开页面。离开页面的做法三种轮换：
  replace  键盘还开着时直接重开页面（清掉任务重建），以前两次出事前就是这样
  home     回桌面
  back     返回键关掉页面
每次开页面比三样：系统记的（mInputShown、mWindowVisible）、截图里有没有键盘、无障碍树里有没有工具栏。
系统说显示而截图里没有，就当场存窗口、SurfaceFlinger 图层、输入法状态与键盘进程的 Java 线程栈。
开跑前先验量具：键盘开着截图要读成有，收起要读成无，分不出就不跑。
"""
import argparse
import collections
import itertools
import re
import struct
import time
import traceback

import loop
from loop import APP, HOME, PAGE, Failed, driver

WAITS = (10, 30, 55, 90)
LEAVES = ("replace", "home", "back")
# 页面空白处与键盘差这么多才算一个不同的像素；下半屏超过这个比例不同就算键盘画出来了
PIXEL_DIFFERENCE = 24
DRAWN_SHARE = 0.05


def drawn_share(raw):
    """screencap 的原始输出里，下部键盘区与页面底色不同的像素比例。"""
    width, height = struct.unpack_from("<II", raw)
    pixels = memoryview(raw)[len(raw) - width * height * 4:]

    def at(x, y):
        start = (y * width + x) * 4
        return pixels[start], pixels[start + 1], pixels[start + 2]
    background = at(width - 5, int(height * 0.4))
    different = total = 0
    for y in range(int(height * 0.68), int(height * 0.93), 6):
        for x in range(4, width, 6):
            total += 1
            different += max(abs(a - b) for a, b in zip(at(x, y), background)) > PIXEL_DIFFERENCE
    return round(different / total, 3)


class Missing(loop.Loop):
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

    def gauge(self):
        self.open_page()
        driver.wait_for("keyboard for the gauge", lambda: (self.state() or {}).get("imeVisible"), 120)
        time.sleep(3)
        shown = self.screen_share()
        self.sh("input keyevent KEYCODE_BACK")
        time.sleep(3)
        hidden = self.screen_share()
        self.log(kind="gauge", shown=shown, hidden=hidden)
        if not (shown > DRAWN_SHARE > hidden):
            self.shot("gauge-failed")
            raise SystemExit(f"BAD gauge: the screenshot check cannot tell shown ({shown}) from hidden ({hidden})")
        self.sh("input keyevent KEYCODE_HOME")

    def capture(self, name):
        self.shot(name)
        pid = (self.sh(f"pidof {APP}").split() or [""])[0]
        commands = [("input_method", "dumpsys input_method"), ("windows", "dumpsys window windows"),
                    ("insets", "dumpsys window insets"), ("displays", "dumpsys window displays"),
                    ("layers", "dumpsys SurfaceFlinger --list"), ("surfaceflinger", "dumpsys SurfaceFlinger"),
                    ("gfxinfo", f"dumpsys gfxinfo {APP} framestats"), ("meminfo", f"dumpsys meminfo {APP}"),
                    ("threads", f"ps -T -p {pid} -o TID,STAT,TIME,CMD" if pid else "echo no process"),
                    ("stacks", f"debuggerd -j {pid}" if pid else "echo no process"),
                    ("markers", f"cat {HOME}/shared_prefs/msime_upgrade.xml"), ("logcat", "logcat -d -b all")]
        for suffix, command in commands:
            try:
                text = self.sh(command)
            except Exception as error:  # 一样取不到不影响其余的
                text = repr(error)
            (self.out / f"{name}.{suffix}.txt").write_text(text, encoding="utf-8", errors="replace")
        return pid

    def look(self, name, record):
        """开完页面后量一次；不一致就取证，再看它自己好不好、点一下和重开好不好。"""
        found = self.until_drawn(6)
        if found["system"] and not found["drawn"]:
            found = self.until_drawn(4)
        nodes = {n.get("resource-id") for n in self.nodes()}
        record.update(found, toolbar_in_tree=f"{APP}:id/toolbar" in nodes,
                      page_says=(self.state() or {}).get("imeVisible"))
        record["mismatch"] = found["system"] and not found["drawn"]
        record["ok"] = found["system"] and found["drawn"]
        if not record["ok"]:
            record["pid"] = self.capture(name)
            record["after_30s"] = self.until_drawn(30)
            self.tap_field(self.field_box())
            record["after_tap"] = self.until_drawn(6)
            self.open_page()
            record["after_reopen"] = self.until_drawn(8)
        elif not record["toolbar_in_tree"]:
            self.capture(name)

    def upgrade_round(self, number):
        self.restore("large")
        self.sh("logcat -b all -c")
        self.install(self.new, "-r", "--abi", "x86_64")
        # 系统在旧键盘进程结束约 3 秒内不会重绑键盘服务，立刻开输入框键盘会弹不出来；那是另一条
        time.sleep(8)
        self.open_page()
        first = {"kind": "open", "round": number, "version": self.args.version, "wait": "first", "leave": None}
        self.look(f"r{number:02}-first", first)
        self.log(**first)
        typed = self.type_first("ni")
        self.log(kind="typed", round=number, **typed)
        order = list(itertools.permutations(WAITS))[number % 24]
        for index, wait in enumerate(order):
            leave = LEAVES[(number + index) % len(LEAVES)]
            if leave == "home":
                self.sh("input keyevent KEYCODE_HOME")
            elif leave == "back":
                self.sh("input keyevent KEYCODE_BACK")
                self.sh("input keyevent KEYCODE_BACK")
            time.sleep(wait)
            record = {"kind": "open", "round": number, "version": self.args.version, "wait": wait, "leave": leave,
                      "drawn_before_reopen": None, "mismatch_idle": False}
            if leave == "replace":
                # 键盘一直开着等了这么久：重开之前先看它还在不在
                before = self.sense()
                record.update(drawn_before_reopen=before, mismatch_idle=before["system"] and not before["drawn"])
                if record["mismatch_idle"]:
                    self.capture(f"r{number:02}-{index}-{wait}s-idle")
            self.open_page()
            self.look(f"r{number:02}-{index}-{wait}s-{leave}", record)
            self.log(**record)
            if record["ok"]:
                self.type_first("ni")

    def run(self):
        if not self.d.become_root():
            raise SystemExit("adb root not available")
        driver.use_chinese(self.d)
        driver.settle(self.d)
        self.sh("svc power stayon true; settings put system screen_off_timeout 1800000; "
                "settings put secure show_ime_with_hard_keyboard 1; logcat -G 16M")
        self.log(kind="device", api=self.sh("getprop ro.build.version.sdk"),
                 image=self.sh("getprop ro.build.fingerprint"))
        self.old = self.sign(self.args.old, "old.apk")
        self.new = self.sign(self.args.new, "new.apk")
        self.install(str(loop.Path(self.args.page).resolve()), "-r", "-t")
        self.seed("large")
        self.restore("large")
        self.gauge()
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
                    self.capture(f"error-{number:02}")
                except Exception:
                    traceback.print_exc()
                self.d.adb("wait-for-device", check=False, timeout=120)
            number += 1
        opens = [r for r in self.records if r["kind"] == "open"]
        groups = collections.defaultdict(list)
        for record in opens:
            groups[(str(record["wait"]), str(record["leave"]))].append(record)
        for (wait, leave), group in sorted(groups.items()):
            mismatch = sum(r["mismatch"] for r in group)
            idle = sum(r.get("mismatch_idle", False) for r in group)
            other = sum(not r["ok"] and not r["mismatch"] for r in group)
            unseen = sum(r["ok"] and not r["toolbar_in_tree"] for r in group)
            print(("BAD " if mismatch or idle or other else "ok ") + f"{self.args.version} wait={wait} leave={leave}: "
                  f"said shown but not drawn {mismatch}/{len(group)}, same while idle {idle}, not said shown {other}, "
                  f"drawn but missing from the tree {unseen}", flush=True)
        if errors or not opens or any(not r["ok"] or r.get("mismatch_idle") for r in opens):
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
