"""换键盘时页面把「要键盘」丢掉：页面与本应用键盘同不同进程、系统键盘冷热，分开量。

每次：输入框开着、本应用键盘弹出 → 换成系统键盘，看它出不出来 → 换回本应用键盘，看它出不出来
→ 没出来的点一下输入框。另记换键盘期间页面发出的 HIDE_SOFT_INPUT_BY_INSETS_API 次数。
"""
import argparse
import collections
import itertools
import time

import common
import stuck
from stuck import LATIN

EDITORS = ("self-auto", "other-auto")
TEMPERATURES = ("cold", "warm")


class Race(stuck.Stuck):
    def hides(self):
        lines = self.d.shell("logcat -d -s ImeTracker:*", check=False).splitlines()
        return sum("onRequestHide" in line and "HIDE_SOFT_INPUT_BY_INSETS_API" in line for line in lines)

    def attempt(self, editor, temperature, number):
        d = self.d
        d.shell("input keyevent KEYCODE_HOME")
        self.select()
        d.shell("am force-stop app.msime.other.dev")
        self.open(editor)
        if self.up(15) is None:
            d.shell("input keyevent KEYCODE_HOME")
            time.sleep(4)
            self.open(editor)
            if self.up(15) is None:
                raise RuntimeError("our keyboard never came up before switching")
        if temperature == "cold":
            d.shell(f"am force-stop {LATIN}")
            time.sleep(1)
        d.shell("logcat -c", check=False)
        d.shell(f"ime enable {self.system}; ime set {self.system}")
        to_system = self.up(8)
        time.sleep(2)
        d.shell(f"ime set {self.ours}")
        back = self.up(8)
        record = {"scene": f"{editor}/{temperature}", "label": str(number), "to_system": to_system, "back": back,
                  "hides": self.hides(), "ok": to_system is not None and back is not None}
        if back is None:
            self.tap_field()
            record["back_after_tap"] = self.up(6)
        if not record["ok"]:
            key = (editor, temperature)
            if self.saved[key] < 3:
                self.saved[key] += 1
                self.evidence(f"race-{editor}-{temperature}-{number}")
        self.run.log(**record)
        d.shell(f"ime disable {self.system}")
        d.shell("input keyevent KEYCODE_HOME")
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
    race = Race(run, "ours", args.apk)
    race.select()
    totals = collections.defaultdict(collections.Counter)
    deadline = time.monotonic() + args.minutes * 60
    plan = ((editor, temperature) for _ in itertools.count() for editor in EDITORS for temperature in TEMPERATURES)
    for number, (editor, temperature) in enumerate(plan):
        if time.monotonic() > deadline:
            break
        try:
            record = race.attempt(editor, temperature, number)
        except Exception as error:  # 单次出错记下，继续下一次
            run.failure(f"{editor}-{temperature}-{number}", error)
            run.d.shell("input keyevent KEYCODE_HOME", check=False)
            continue
        total = totals[(editor, temperature)]
        total["tried"] += 1
        total["system"] += record["to_system"] is None
        total["back"] += record["back"] is None
        total["tap"] += record.get("back_after_tap") is not None
    for (editor, temperature), c in sorted(totals.items()):
        word = "BAD" if c["system"] or c["back"] else "ok"
        print(f"{word} {editor}/{temperature}: system keyboard missing {c['system']}/{c['tried']}, ours missing after "
              f"switching back {c['back']}, of those one tap fixed {c['tap']}", flush=True)
    run.save("logcat.txt", run.d.shell("logcat -d -t 8000", check=False))
    run.finish()


if __name__ == "__main__":
    main()
