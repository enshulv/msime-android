"""覆盖安装时输入框一直开着、卡住之后：用户哪个最省事的动作能救回来。

每次只试一个动作（不让前一个动作替后一个打底）：装前页面开着、键盘弹过又收起或开着，覆盖安装，
等 6 秒，确认点输入框弹不出来，然后做这一个动作，看键盘不用再点就出来没有、点一下出来没有。
"""
import argparse
import collections
import itertools
import time
import uuid

import common
import stuck_update
from common import ME, OTHER, E2E, driver

ACTIONS = ("other-field", "shade", "rotate", "switch-keyboard", "home", "lock")


class Recover(stuck_update.Update):
    def page(self, field):
        self.d.shell(f"am start -W -f 0x10008000 -n {OTHER}/{E2E}E2eActivity --es field {field} "
                     f"--es nonce {uuid.uuid4().hex[:8]} --ez manual true")

    def fields(self):
        return [n for n in self.run.system_dump().iter("node") if "EditText" in (n.get("class") or "")]

    def act(self, action):
        d = self.d
        if action == "other-field":
            fields = self.fields()
            self.run.tap_node(fields[1])
        elif action == "shade":
            d.shell("cmd statusbar expand-notifications")
            time.sleep(1.5)
            d.shell("cmd statusbar collapse")
        elif action == "rotate":
            d.shell("settings put system accelerometer_rotation 0; settings put system user_rotation 1")
            time.sleep(3)
            d.shell("settings put system user_rotation 0")
        elif action == "switch-keyboard":
            other = self.system if self.which == "ours" else self.ours
            d.shell(f"ime enable {other}; ime set {other}")
            time.sleep(1.5)
            self.select()
        elif action == "home":
            d.shell("input keyevent KEYCODE_HOME")
            time.sleep(1.5)
            d.shell(f"am start -W -f 0x10000000 -n {OTHER}/{E2E}E2eActivity")
        else:
            d.shell("input keyevent KEYCODE_SLEEP")
            time.sleep(2)
            d.shell("input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard")

    def tap_first(self):
        fields = self.fields()
        if not fields:
            return False
        self.run.tap_node(fields[0])
        return True

    def attempt(self, action, state, number):
        d = self.d
        d.shell("input keyevent KEYCODE_HOME")
        self.select()
        self.page("two_fields")
        time.sleep(0.5)
        self.tap_first()
        if self.up(15) is None:
            d.shell("input keyevent KEYCODE_HOME")
            time.sleep(4)
            self.page("two_fields")
            self.tap_first()
            if self.up(15) is None:
                raise RuntimeError("keyboard never came up before the update")
        if state == "hidden":
            d.shell("input keyevent KEYCODE_BACK")
            driver.wait_for("keyboard hidden", lambda: not self.status()[1], 10)
        d.shell("logcat -b all -c", check=False)
        self.reinstall()
        time.sleep(6)
        record = {"scene": f"{self.which}/{state}/{action}", "label": str(number)}
        if self.up(2) is None:
            self.tap_first()
        if self.up(6) is not None:
            record.update(ok=True, stuck=False)
        else:
            self.act(action)
            alone = self.up(5)
            tapped = None
            if alone is None:
                self.tap_first()
                tapped = self.up(6)
            record.update(ok=alone is not None or tapped is not None, stuck=True, up_without_tap=alone is not None,
                          up_after_tap=tapped is not None, server=self.server(), events=self.events())
            if alone is None and tapped is None:
                self.run.shot(f"not-recovered-{self.which}-{state}-{action}-{number}")
                d.shell("input keyevent KEYCODE_HOME")
                time.sleep(4)
        self.run.log(**record)
        d.shell("input keyevent KEYCODE_HOME")
        return record


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--out", required=True)
    parser.add_argument("--ime", choices=("ours", "system"), required=True)
    parser.add_argument("--apk", required=True)
    parser.add_argument("--minutes", type=float, default=50)
    args = parser.parse_args()
    run = common.Run(args.out, {})
    run.session.reset()
    run.log(api=run.api, image=run.d.shell("getprop ro.build.fingerprint").strip(), ime=args.ime)
    probe = Recover(run, args.ime, args.apk)
    probe.select()
    totals = collections.defaultdict(collections.Counter)
    deadline = time.monotonic() + args.minutes * 60
    plan = ((action, state) for _ in itertools.count() for action in ACTIONS for state in ("shown", "hidden"))
    for number, (action, state) in enumerate(plan):
        if time.monotonic() > deadline:
            break
        try:
            record = probe.attempt(action, state, number)
        except Exception as error:  # 单次出错记下，继续下一次
            run.failure(f"{action}-{state}-{number}", error)
            run.d.shell("input keyevent KEYCODE_HOME", check=False)
            continue
        total = totals[(action, state)]
        total["tried"] += 1
        total["stuck"] += record["stuck"]
        total["alone"] += record.get("up_without_tap", False)
        total["tap"] += record.get("up_after_tap", False)
    for (action, state), c in sorted(totals.items()):
        word = "ok" if c["alone"] + c["tap"] == c["stuck"] else "BAD"
        print(f"{word} {args.ime}/{state}/{action}: stuck {c['stuck']}/{c['tried']}, then up without tap {c['alone']}, "
              f"after one tap {c['tap']}", flush=True)
    run.save("logcat.txt", run.d.shell("logcat -d -t 8000", check=False))
    run.finish()


if __name__ == "__main__":
    main()
