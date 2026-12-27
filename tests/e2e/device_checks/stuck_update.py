"""覆盖安装之后键盘出不出来：按「更新时输入框处在什么状态」和「更新后隔多久」分档。

状态：shown 键盘开着时更新；after 更新后才打开输入框；hidden 页面在前台、键盘收起时更新；
return 页面先开着、更新后回桌面再切回。卡住时记下系统手上有没有键盘服务的接口。
--falsify 时只做 after/0，卡住后依次试应用自己做得到的三个动作，看哪个让系统重新拿到接口。
"""
import argparse
import collections
import itertools
import re
import time
import uuid

import common
import stuck
from common import E2E, ME, driver

EDITORS = ("other-manual", "other-auto")
# 先跑决定真实用户会不会撞上的两格
CELLS = [("shown", 0), ("shown", 5), ("shown", 30), ("after", 5), ("after", 30), ("after", 0),
         ("hidden", 5), ("hidden", 0), ("return", 5), ("return", 0), ("hidden", 30), ("return", 30)]


class Update(stuck.Stuck):
    def __init__(self, run, which, apk):
        super().__init__(run, which, apk)
        self.boxes = {}
        self.parts = []
        if which == "system":
            # 系统键盘用它自己装着的那几个安装包原样重装
            for number, line in enumerate(self.d.shell(f"pm path {self.package}").split()):
                local = str(run.out.parent / f"system-{number}.apk")
                self.d.adb("pull", line.split(":", 1)[1], local)
                self.parts.append(local)

    def reinstall(self):
        if self.which == "ours":
            out = self.d.shell("pm install -r -t /data/local/tmp/main.apk")
        else:
            out = self.d.adb("install-multiple", "-r", *self.parts, timeout=600).decode(errors="replace")
        if "Success" not in out:
            raise RuntimeError(f"reinstall failed: {out.strip()[-300:]}")

    def clock(self):
        return float(self.d.shell("date +%s.%N"))

    def server(self):
        text = self.d.shell("dumpsys input_method", check=False)
        start = text.find("mBindingController:")
        block = text[start:start + 3000]
        found = {key: (re.search(rf"\b{key}=(\S+)", block) or [None, None])[1]
                 for key in ("mHasMainConnection", "mCurMethod", "mVisibleBound")}
        found["mCurMethod"] = None if found["mCurMethod"] is None else found["mCurMethod"] != "null"
        return found

    def events(self):
        lines = self.d.shell("logcat -b events -d", check=False).splitlines()
        wanted = re.compile(rf"imf_|(am_proc_start|am_create_service|am_destroy_service|am_proc_died|am_kill)"
                            rf".*{re.escape(self.package)}")
        return [line[6:220] for line in lines if wanted.search(line)][-25:]

    def tap_known(self, editor):
        """第一次用界面树找输入框并记住位置；之后直接点，免得取树的两三秒混进间隔里。"""
        if editor not in self.boxes:
            fields = [n for n in self.run.system_dump().iter("node") if "EditText" in (n.get("class") or "")]
            if not fields:
                return False
            self.boxes[editor] = common.tap_point(fields[0], self.run.screen())
        x, y = self.boxes[editor]
        self.d.shell(f"input tap {x} {y}")
        return True

    def open_and_wait(self, editor):
        self.open(editor)
        if editor == "other-manual":
            time.sleep(0.3)
            self.tap_known(editor)

    def trial(self, state, delay, editor, number, falsify=None):
        scene = f"{self.which}/{state}/{delay}s/{editor}"
        d = self.d
        d.shell("input keyevent KEYCODE_HOME")
        self.select()
        before_ready = None
        if state != "after":
            self.open_and_wait(editor)
            before_ready = self.up(15)
            if before_ready is None:
                # 上一次留下的卡顿会让这次没有起点，切走再回
                d.shell("input keyevent KEYCODE_HOME")
                time.sleep(4)
                self.open_and_wait(editor)
                before_ready = self.up(15)
            if before_ready is None:
                raise RuntimeError("keyboard never came up before the update")
            if state == "hidden":
                d.shell("input keyevent KEYCODE_BACK")
                driver.wait_for("keyboard hidden", lambda: not self.status()[1], 10)
        else:
            d.shell("am force-stop app.msime.other.dev")
        d.shell("logcat -b all -c", check=False)
        self.reinstall()
        installed = self.clock()
        if state == "return":
            d.shell("input keyevent KEYCODE_HOME")
        time.sleep(delay)
        record = {"scene": scene, "label": str(number), "server_before_action": self.server()}
        opened = self.clock()
        tapped = False
        if state == "after":
            self.open_and_wait(editor)
        elif state == "return":
            self.back_to(editor)
            if editor == "other-manual":
                time.sleep(0.3)
                tapped = self.tap_known(editor)
        else:
            record["up_without_action"] = self.up(2)
            if record["up_without_action"] is None:
                tapped = self.tap_known(editor)
        record["action_after_install"] = round(opened - installed, 1)
        seconds = self.up(10)
        record.update(ok=seconds is not None, seconds=seconds, tapped=tapped, server=self.server(),
                      events=self.events(), tracker=self.tracker())
        if seconds is None:
            name = f"stuck-{self.which}-{state}-{delay}-{editor}-{number}"
            if self.saved[(state, delay, editor)] < 1:
                self.saved[(state, delay, editor)] += 1
                self.evidence(name)
                self.run.save(f"{name}.events.txt", d.shell("logcat -b events -d", check=False))
                self.run.save(f"{name}.services.txt",
                              d.shell(f"dumpsys activity services {self.package}", check=False))
            else:
                self.run.shot(name)
            if falsify:
                record["falsify"] = self.falsify(falsify, editor)
            record["recovered_by"], record["tried"] = self.recover(editor, ("tap", "switch", "lock"))
            record["server_after_recovery"] = self.server()
            record["events_after_recovery"] = self.events()
        self.run.log(**record)
        d.shell("input keyevent KEYCODE_HOME")
        return record

    def falsify(self, what, editor):
        """三个动作都只用应用自己也能做的事；看系统有没有重新拿到接口，再看点一下出不出来。"""
        d = self.d
        time.sleep(4)
        if what == "startservice":
            out = d.shell(f"am startservice -n {ME}/app.msime.android.MSIMEInputService", check=False)
        elif what == "toggle":
            component = f"{ME}/app.msime.android.upgrade.PackageReplacedReceiver"
            out = d.shell(f"pm disable {component}; sleep 1; pm enable {component}", check=False)
        else:
            out = d.shell(f"am start -W -n {ME}/app.msime.android.home.HomeActivity", check=False)
        time.sleep(3)
        after_action = self.server()
        if what == "ownapp":
            self.back_to(editor)
            time.sleep(0.5)
        self.tap_known(editor)
        return {"what": what, "output": out.strip()[-200:], "server_after_action": after_action,
                "up_after_tap": self.up(6), "server_after_tap": self.server()}


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--out", required=True)
    parser.add_argument("--ime", choices=("ours", "system"), required=True)
    parser.add_argument("--apk", required=True)
    parser.add_argument("--falsify", action="store_true")
    parser.add_argument("--minutes", type=float, default=60)
    args = parser.parse_args()
    run = common.Run(args.out, {})
    run.session.reset()
    run.log(api=run.api, image=run.d.shell("getprop ro.build.fingerprint").strip(), ime=args.ime)
    probe = Update(run, args.ime, args.apk)
    probe.select()
    totals = collections.defaultdict(lambda: [0, 0])
    deadline = time.monotonic() + args.minutes * 60
    if args.falsify:
        plan = ((("after", 0), "other-manual", what) for _ in itertools.count()
                for what in ("startservice", "toggle", "ownapp"))
    else:
        plan = ((cell, editor, None) for _ in itertools.count() for cell in CELLS for editor in EDITORS)
    for number, ((state, delay), editor, what) in enumerate(plan):
        if time.monotonic() > deadline:
            break
        try:
            record = probe.trial(state, delay, editor, number, what)
        except Exception as error:  # 单次出错记下，继续下一次
            run.failure(f"{state}-{delay}-{editor}-{number}", error)
            run.d.shell("input keyevent KEYCODE_HOME", check=False)
            continue
        total = totals[(state, delay, editor, what or "")]
        total[1] += 1
        total[0] += not record["ok"]
    for (state, delay, editor, what), (bad, count) in sorted(totals.items()):
        text = f"{args.ime}/{state}/{delay}s/{editor} {what}: stuck {bad}/{count}"
        print(("BAD " if bad else "ok ") + text, flush=True)
    run.save("logcat.txt", run.d.shell("logcat -d -t 8000", check=False))
    run.finish()


if __name__ == "__main__":
    main()
