"""键盘不出来：同样的步骤分别用本应用的键盘和系统自带键盘，看谁会卡住，卡住后哪种用户动作救得回来。

卡住 = 做了唤出键盘的动作后 10 秒内，系统没有 mInputShown=true 且输入法窗口可见。
触发方式是打开输入框之前对键盘做的事；编辑器分页面自己反复 showSoftInput 的、只靠手点的、系统应用的。
"""
import argparse
import collections
import itertools
import re
import time
import uuid

import common
from common import E2E, ME, OTHER, driver

LATIN = "com.google.android.inputmethod.latin"
EDITORS = ("other-manual", "other-auto", "search", "self-auto")


class Stuck:
    def __init__(self, run, which, apk):
        self.run, self.d, self.which = run, run.d, which
        listed = self.d.shell("ime list -a -s").split()
        self.ours = next(i for i in listed if i.startswith(ME + "/"))
        self.system = next(i for i in listed if i.startswith(LATIN + "/"))
        self.ime = self.ours if which == "ours" else self.system
        self.package = self.ime.split("/")[0]
        self.d.adb("push", apk, "/data/local/tmp/main.apk")
        self.d.shell("logcat -G 16M", check=False)
        self.saved = collections.Counter()

    def select(self):
        self.d.shell(f"ime enable {self.ime}; ime set {self.ime}")

    def trigger(self, name):
        d = self.d
        d.shell("input keyevent KEYCODE_HOME")
        time.sleep(1)
        if name == "force-stop":
            d.shell(f"am force-stop {self.package}")
            self.select()
        elif name == "killed":
            pid = d.shell(f"pidof {self.package}", check=False).strip()
            if pid:
                d.shell(f"kill -9 {pid.split()[0]}", check=False)
            time.sleep(1)
        elif name == "switched":
            other = self.system if self.which == "ours" else self.ours
            d.shell(f"ime enable {other}; ime set {other}")
            time.sleep(1)
            self.select()
        elif name == "update":
            d.shell("pm install -r -t /data/local/tmp/main.apk")

    def component(self, editor):
        return f"{ME if editor == 'self-auto' else OTHER}/{E2E}E2eActivity"

    def open(self, editor):
        if editor == "search":
            self.d.shell("am start -W -f 0x10008000 -a android.settings.APP_SEARCH_SETTINGS")
            return
        manual = " --ez manual true" if editor == "other-manual" else ""
        self.d.shell(f"am start -W -f 0x10008000 -n {self.component(editor)} --es field text "
                     f"--es nonce {uuid.uuid4().hex[:8]}{manual}")

    def back_to(self, editor):
        """从桌面回到原来的页面，不重建。"""
        if editor == "search":
            self.d.shell("am start -W -f 0x10000000 -a android.settings.APP_SEARCH_SETTINGS")
        else:
            self.d.shell(f"am start -W -f 0x10000000 -n {self.component(editor)}")

    def tap_field(self):
        fields = [n for n in self.run.system_dump().iter("node") if "EditText" in (n.get("class") or "")]
        if not fields:
            return False
        self.run.tap_node(fields[0])
        return True

    def status(self):
        shown = "mInputShown=true" in self.d.shell("dumpsys input_method | grep mInputShown", check=False)
        window = self.d.shell("dumpsys window InputMethod", check=False)
        self.flags = dict(re.findall(r"(mHasSurface|isOnScreen|isVisible|mDrawState|shown)=(\w+)", window))
        visible = self.flags.get("isOnScreen") == "true" and self.flags.get("isVisible") == "true"
        return shown, visible

    def up(self, timeout):
        started = time.monotonic()
        while True:
            shown, visible = self.status()
            if shown and visible:
                return round(time.monotonic() - started, 1)
            if time.monotonic() - started > timeout:
                return None
            time.sleep(0.5)

    def tracker(self):
        lines = self.d.shell("logcat -d -s ImeTracker:* InsetsController:*", check=False).splitlines()
        count = collections.Counter()
        for line in lines:
            found = re.search(r"(onRequestShow|onCancelled|onFailed|onShown)( at \S+)?", line)
            if found:
                count[found.group(0)] += 1
        return dict(count)

    def evidence(self, name):
        self.run.shot(name)
        self.run.save(f"{name}.input_method.txt", self.d.shell("dumpsys input_method", check=False))
        self.run.save(f"{name}.window.txt", self.d.shell("dumpsys window windows", check=False))
        self.run.save(f"{name}.logcat.txt", self.d.shell("logcat -d", check=False))

    def recover(self, editor, order):
        """依次试用户会做的动作，返回第一个让键盘出来的。"""
        def tap():
            self.tap_field()

        def switch():
            self.d.shell("input keyevent KEYCODE_HOME")
            time.sleep(2)
            self.back_to(editor)

        def lock():
            self.d.shell("input keyevent KEYCODE_SLEEP")
            time.sleep(3)
            self.d.shell("input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard")

        actions = {"tap": tap, "switch": switch, "lock": lock}
        tried = []
        for name in order:
            actions[name]()
            tried.append(name)
            if self.up(6) is not None:
                return name, tried
            if name != "tap":
                tap()
                tried.append(name + "+tap")
                if self.up(6) is not None:
                    return name + "+tap", tried
        self.open(editor)
        time.sleep(1)
        if editor in ("other-manual", "search"):
            tap()
        tried.append("reopen")
        return ("reopen" if self.up(10) is not None else None), tried

    def trial(self, trigger, editor, number, order):
        scene = f"{self.which}/{trigger}/{editor}"
        self.d.shell("logcat -c", check=False)
        self.trigger(trigger)
        self.open(editor)
        tapped = None
        if editor == "other-manual":
            time.sleep(1.5)
            tapped = self.tap_field()
        seconds = self.up(10)
        if seconds is None and editor == "search" and not self.status()[0]:
            tapped = self.tap_field()
            seconds = self.up(10)
        record = {"scene": scene, "label": str(number), "ok": seconds is not None, "seconds": seconds,
                  "tapped": tapped, "tracker": self.tracker(), "status": self.status(), "window": self.flags,
                  "ime": self.d.shell("settings get secure default_input_method").strip()}
        if seconds is None:
            name = f"stuck-{self.which}-{trigger}-{editor}-{number}"
            key = (trigger, editor)
            if self.saved[key] < 2:
                self.saved[key] += 1
                self.evidence(name)
            else:
                self.run.shot(name)
            record["recovered_by"], record["tried"] = self.recover(editor, order)
        self.run.log(**record)
        self.d.shell("input keyevent KEYCODE_HOME")
        return record


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--out", required=True)
    parser.add_argument("--ime", choices=("ours", "system"), required=True)
    parser.add_argument("--triggers", required=True)
    parser.add_argument("--apk", required=True)
    parser.add_argument("--rounds", type=int, default=6)
    parser.add_argument("--minutes", type=float, default=50)
    args = parser.parse_args()
    run = common.Run(args.out, {})
    run.session.reset()
    run.log(api=run.api, image=run.d.shell("getprop ro.build.fingerprint").strip(), ime=args.ime)
    stuck = Stuck(run, args.ime, args.apk)
    stuck.select()
    orders = list(itertools.permutations(("tap", "switch", "lock")))
    totals = collections.defaultdict(lambda: [0, 0])
    recovered = collections.Counter()
    deadline = time.monotonic() + args.minutes * 60
    met = 0
    for number in range(args.rounds):
        for trigger in args.triggers.split(","):
            for editor in EDITORS:
                if time.monotonic() > deadline:
                    break
                try:
                    record = stuck.trial(trigger, editor, number, orders[met % len(orders)])
                except Exception as error:  # 单次出错记下，继续下一次
                    run.failure(f"{trigger}-{editor}-{number}", error)
                    continue
                total = totals[f"{args.ime}/{trigger}/{editor}"]
                total[1] += 1
                if not record["ok"]:
                    met += 1
                    total[0] += 1
                    recovered[(trigger, editor, orders[(met - 1) % len(orders)][0], record["recovered_by"])] += 1
    for scene, (bad, count) in sorted(totals.items()):
        print(f"BAD {scene}: stuck {bad}/{count}" if bad else f"ok {scene}: 0/{count}", flush=True)
    for (trigger, editor, first, by), count in sorted(recovered.items(), key=str):
        print(f"recovery {args.ime}/{trigger}/{editor} first={first} by={by} x{count}", flush=True)
    run.save("logcat.txt", run.d.shell("logcat -d -t 8000", check=False))
    run.finish()


if __name__ == "__main__":
    main()
