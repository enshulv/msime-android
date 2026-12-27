#!/usr/bin/env python3
"""像真实用户那样在模拟器上连着用一遍：一次一个场景，看编辑框里最后的文字。

    bash tests/e2e/emulator.sh python3 tests/e2e/personas/day.py chat --apk app-debug.apk --out results

装的是调试包（应用编号带 .dev，测试页在同一个包里）。一步不对就记下期望、实得和截图，换新编辑框接着做下一步。
"""
import argparse
import json
import os
import re
import sys
import time
import traceback
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

import driver  # noqa: E402
import keyboard  # noqa: E402

APP = driver.PACKAGE
SHUANGPIN = {"chinese_scheme": 1}
NINE = {"keyboard_type": 1}


class Day:
    def __init__(self, device, out):
        self.device = device
        self.out = out
        self.records = []
        self.session = None

    def use(self, prefs=None, reset=True):
        self.session = driver.Session(self.device, self.out, prefs or {})
        if reset:
            self.session.reset()
        return self.session

    def step(self, name, action):
        started = time.monotonic()
        print(f"STEP {name}", flush=True)
        record = {"name": name, "ok": True}
        try:
            record["result"] = action()
        except Exception as error:
            traceback.print_exc()
            record.update(ok=False, error=f"{error!r}"[:900])
            try:
                self.session.shot(f"failed-{name}")
                record["editor"] = self.session.result()
            except Exception as again:
                print(f"no evidence: {again!r}", flush=True)
        record["seconds"] = round(time.monotonic() - started, 1)
        print(("ok   " if record["ok"] else "BAD  ") + name + " " + json.dumps(record, ensure_ascii=False)[:700],
              flush=True)
        self.records.append(record)
        self.save()
        return record["ok"]

    def save(self):
        (self.out / "records.json").write_text(json.dumps(self.records, ensure_ascii=False, indent=1), "utf-8")

    # 打字

    def open(self, field="text"):
        self.session.open(field)

    def keys(self, names):
        self.session.type_keys(list(names))

    def tap(self, name):
        self.session.tap_key(name)
        time.sleep(0.3)

    def expect(self, committed, preedit="", seconds=12):
        deadline = time.monotonic() + seconds
        while True:
            actual = self.session.result()
            if actual and actual["committed"] == committed and (preedit is None or actual["preedit"] == preedit):
                return actual["committed"]
            if time.monotonic() > deadline:
                got = actual and (actual["committed"], actual["preedit"])
                raise AssertionError(f"wanted {committed!r}, the editor has (committed, preedit) = {got!r}")
            time.sleep(0.3)

    def say(self, keys, text, before=""):
        self.keys(keys)
        time.sleep(0.6)
        self.tap("space")
        return self.expect(before + text)

    # 系统界面

    def nodes(self):
        for node in self.session.dump().iter("node"):
            label = node.get("text") or node.get("content-desc")
            if label:
                yield label, node

    def ui_tap(self, wanted, seconds=20, last=False):
        deadline = time.monotonic() + seconds
        while True:
            hits = [n for label, n in self.nodes() if wanted in label]
            if hits:
                self.session._tap_node(hits[-1 if last else 0])
                time.sleep(2)
                return
            if time.monotonic() > deadline:
                raise AssertionError(f"no {wanted!r} on screen: {[label for label, _ in self.nodes()][:40]}")
            time.sleep(1)


# 场景一：新用户

def newuser(day):
    d = day.device
    s = day.use(reset=False)

    def fresh():
        d.shell(f"pm clear {APP}")
        d.shell("input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard; settings put secure show_ime_with_hard_keyboard 1")
        d.shell(f"am start -W -f 0x10008000 -n {APP}/app.msime.android.home.HomeActivity")
        time.sleep(5)
        s.shot("home-first-open")
        return [label for label, _ in day.nodes()][:30]

    def enable():
        day.ui_tap("启用输入法")
        s.shot("system-keyboard-list")
        row = driver.wait_for("our keyboard listed", lambda: next(
            (n for label, n in day.nodes() if "水杉" in label), None), 20)
        _, top, _, bottom = driver._bounds(row)
        switches = [n for n in s.dump().iter("node") if n.get("checkable") == "true"
                    or n.get("class", "").endswith("Switch")]
        assert switches, "no switch in the system keyboard list"
        middle = (top + bottom) / 2
        s._tap_node(min(switches, key=lambda n: abs((driver._bounds(n)[1] + driver._bounds(n)[3]) / 2 - middle)))
        for attempt in range(3):
            time.sleep(2)
            button = next((n for label, n in day.nodes() if label in ("确定", "确认")), None)
            if button is None:
                break
            s.shot(f"system-warning-{attempt}")
            s._tap_node(button)
        listed = d.shell("ime list -s")
        assert APP + "/" in listed, f"not enabled: {listed}"
        d.shell("input keyevent KEYCODE_BACK")
        time.sleep(2)
        s.shot("home-after-enable")

    def select():
        day.ui_tap("选择输入法")
        s.shot("system-picker")
        day.ui_tap("水杉", last=True)
        current = d.shell("settings get secure default_input_method").strip()
        assert current.startswith(APP + "/"), f"default is {current}"
        time.sleep(2)
        s.shot("home-after-select")
        return [label for label, _ in day.nodes()][:30]

    def fall_back():
        """界面上没启用或没选成时用命令补上，后面几步才有意义；上面的失败照记。"""
        current = d.shell("settings get secure default_input_method").strip()
        if not current.startswith(APP + "/"):
            ime = driver.keyboard_of(d.shell("ime list -a -s"))
            d.shell(f"ime enable {ime}; ime set {ime}")
            return {"set_by_command": ime}
        return {"set_by_command": None}

    def first():
        started = time.monotonic()
        day.open("text")
        s.shot("first-keyboard")
        return {"seconds_to_keyboard": round(time.monotonic() - started, 1)}

    def reboot():
        d.adb("reboot")
        time.sleep(10)
        d.adb("wait-for-device", timeout=300)
        driver.wait_for("boot", lambda: d.shell("getprop sys.boot_completed", check=False).strip() == "1", 420)
        d.become_root()
        d.shell("input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard; settings put secure show_ime_with_hard_keyboard 1")
        current = d.shell("settings get secure default_input_method").strip()
        assert current.startswith(APP + "/"), f"after reboot the default is {current}"
        started = time.monotonic()
        day.open("text")
        s.shot("keyboard-after-reboot")
        waited = round(time.monotonic() - started, 1)
        day.say("nihao", "你好")
        return {"seconds_to_keyboard": waited}

    day.step("open-the-app", fresh)
    day.step("enable-in-system-settings", enable)
    day.step("select-as-default", select)
    day.step("default-after-setup", fall_back)
    day.step("first-keyboard", first)
    day.step("first-sentence", lambda: (day.open(), day.say("nihao", "你好"),
                                        day.say("jintiantianqihenhao", "今天天气很好", "你好")))
    day.step("type-right-after-reboot", reboot)


# 场景二：聊天

def chat(day):
    s = day.use()

    def short_messages():
        day.open("short_message")
        text = ""
        for keys, word in (("haode", "好的"), ("shoudao", "收到"), ("mashangdao", "马上到"), ("xiexie", "谢谢"),
                           ("meiwenti", "没问题"), ("wanshangjian", "晚上见")):
            text = day.say(keys, word, text)

    def send_key():
        day.open("send_line")
        day.say("nihao", "你好")
        day.tap("enter")
        time.sleep(1)
        state = s.result()
        assert "4" in str(state["actions"]).split(",") and state["committed"] == "你好", f"send key gave {state}"

    def enter_in_multiline():
        day.open("send_multiline")
        day.say("nihao", "你好")
        day.tap("enter")
        day.expect("你好\n")

    def cleared_by_page():
        day.open("web_page")
        day.say("nihao", "你好")
        day.ui_tap("clear by script")
        day.expect("")
        day.say("shijie", "世界")

    def cleared_while_composing():
        day.open("web_page")
        day.keys("nihao")
        day.ui_tap("clear by script")
        time.sleep(1)
        day.say("shijie", "世界")

    def delete_one():
        day.open()
        day.say("nihao", "你好")
        day.tap("delete")
        day.expect("你")

    def delete_composing():
        day.open()
        day.keys("nihao")
        for _ in range(5):
            day.tap("delete")
        day.expect("")

    def delete_held():
        day.open("multiline")
        text = day.say("women", "我们")
        text = day.say("mingtian", "明天", text)
        day.say("kaihui", "开会", text)
        s.hold(keyboard.center(s.key_rect("delete")), seconds=4)
        day.expect("")

    def emoji():
        day.open()
        day.say("haode", "好的")
        s.toolbar("emoji")
        s.picker(0)
        time.sleep(1)
        got = s.result()["committed"]
        assert got.startswith("好的") and len(got) > 2, f"no emoji: {got!r}"
        s.shot("emoji-panel")
        day.ui_tap("ABC" if any(x == "ABC" for x, _ in day.nodes()) else "收起")
        day.say("xiexie", "谢谢", got)

    def switch_apps():
        day.open("multiline")
        day.say("nihao", "你好")
        for round_ in range(3):
            day.device.shell("input keyevent KEYCODE_HOME")
            time.sleep(2)
            day.device.shell("am start -a android.settings.SETTINGS")
            time.sleep(3)
            day.device.shell(f"am start -n {driver.PAGE}")
            time.sleep(3)
            s.shot(f"back-{round_}")
        day.expect("你好")
        day.say("shijie", "世界", "你好")

    def leave_while_composing():
        day.open("multiline")
        day.keys("nihao")
        day.device.shell("input keyevent KEYCODE_HOME")
        time.sleep(2)
        day.device.shell(f"am start -n {driver.PAGE}")
        time.sleep(3)
        s.shot("back-while-composing")
        left = s.result()
        day.tap("space")
        time.sleep(1)
        return {"after_return": left, "after_space": s.result()}

    for name, action in (("short-messages", short_messages), ("send-key", send_key), ("enter-in-multiline", enter_in_multiline),
                         ("page-clears-after-send", cleared_by_page),
                         ("page-clears-while-composing", cleared_while_composing), ("delete-one", delete_one),
                         ("delete-while-composing", delete_composing), ("hold-delete", delete_held),
                         ("emoji-then-type", emoji), ("switch-apps-and-continue", switch_apps),
                         ("leave-while-composing", leave_while_composing)):
        day.step(name, action)


# 场景三：办公中英混打

def office(day):
    # 剪贴板历史默认关着，直接开着进场
    s = day.use({"utility.clipboard_history": True})

    def punctuation():
        day.open("multiline")
        day.say("nihao", "你好")
        day.tap(",")
        day.expect("你好，")
        day.say("shijie", "世界", "你好，")
        day.tap(".")
        day.expect("你好，世界。")

    def sentence(keys, text):
        def run():
            day.open("long_message")
            day.say(keys, text)
        return run

    def english():
        day.open("multiline")
        day.tap("lang")
        day.keys("hello")
        day.tap("space")
        day.keys("world")
        day.tap(".")
        try:
            return day.expect("hello world.", preedit=None)
        finally:
            day.tap("lang")

    def mixed():
        day.open("multiline")
        day.say("qingfageiwo", "请发给我")
        day.keys("excel")
        day.tap("space")
        time.sleep(1)
        got = s.result()["committed"]
        assert got.lower().startswith("请发给我excel") or got.lower().startswith("请发给我 excel"), f"got {got!r}"
        return got

    def address(field, pieces, wanted):
        def run():
            day.open(field)
            s.shot(f"{field}-keyboard")
            for piece in pieces:
                if piece == ".":
                    day.tap(".")
                else:
                    day.keys(piece)
            time.sleep(1)
            day.expect(wanted, preedit=None)
        return run

    def capitals():
        day.open("email_subject")
        day.tap("lang")
        try:
            day.tap("shift")
            day.keys("h")
            day.keys("ello")
            day.tap("space")
            return day.expect("Hello ", preedit=None)
        finally:
            day.tap("lang")

    def digits_by_swipe():
        day.open()
        day.say("fangjian", "房间")
        for key in "qwe":
            s.swipe_key(key, "down")
            time.sleep(0.5)
        day.expect("房间123")

    def number_field(field):
        def run():
            day.open(field)
            s.shot(f"{field}-keyboard")
            s.use_layout("number")
            try:
                day.keys("123")
                time.sleep(1)
                return day.expect("123", preedit=None)
            finally:
                s.use_layout("qwerty")
        return run

    def password():
        day.open("password")
        s.shot("password-keyboard")
        day.keys("abc")
        day.expect("abc")

    def paste():
        day.open("multiline")
        day.say("qingkan", "请看")
        s.copy(["复制来的内容"])
        time.sleep(3)
        s.toolbar("clipboard")
        time.sleep(1)
        s.shot("clipboard-panel")
        day.ui_tap("复制来的内容")
        day.expect("请看复制来的内容")

    day.step("punctuation", punctuation)
    for name, keys, text in (("sentence-1", "jintianxiawukaihui", "今天下午开会"),
                             ("sentence-2", "womenmingtianjian", "我们明天见"),
                             ("sentence-3", "qingbawenjianfageiwo", "请把文件发给我"),
                             ("sentence-4", "zhegewentiwozhidaole", "这个问题我知道了"),
                             ("sentence-5", "womenyiqiquchifan", "我们一起去吃饭")):
        day.step(name, sentence(keys, text))
    for name, action in (("english-words", english), ("english-word-in-chinese", mixed),
                         ("web-address", address("uri", ["www", ".", "example", ".", "com"], "www.example.com")),
                         ("email-field", address("email", ["zhangsan", ".", "work"], "zhangsan.work")),
                         ("capital-letter", capitals), ("digits-by-swipe", digits_by_swipe),
                         ("number-field", number_field("number_decimal")),
                         ("number-password-field", number_field("number_password")), ("password-field", password),
                         ("paste-from-clipboard", paste)):
        day.step(name, action)


# 场景四：双拼与九键

def turn(day, landscape):
    """只写 user_rotation 屏幕不一定转；两条 wm 命令一起下，等编辑框所在窗口真的换了宽高。"""
    d, value = day.device, 1 if landscape else 0
    d.shell(f"settings put system accelerometer_rotation 0; settings put system user_rotation {value}")
    d.shell(f"wm set-user-rotation lock {value}", check=False)
    d.shell(f"wm user-rotation lock {value}", check=False)

    def turned():
        state = day.session.state()
        return state and (state["width"] > state["height"]) == landscape and state["imeVisible"]
    driver.wait_for("rotation", turned, 30)
    day.session.wait_ready()
    day.session._nodes = {}


def layouts(day):
    words = {"quanpin": (("nihao", "你好"), ("shijie", "世界"), ("women", "我们")),
             "shuangpin": (("nihc", "你好"), ("uijp", "世界"), ("womf", "我们")),
             "nine": (("64426", "你好"), ("744543", "世界"), ("96636", "我们"))}

    def typing(kind, label):
        def run():
            day.open("multiline")
            text = ""
            for keys, word in words[kind]:
                text = day.say(keys, word, text)
            day.session.shot(label)
        return run

    def switch(prefs):
        """方案与键盘类型改偏好后重开应用，不走设置界面；学到的词和其它文件留着。"""
        d = day.device
        d.shell(f"am force-stop {APP}")
        d.run_as("cat > shared_prefs/msime_settings.xml", data=driver.prefs_xml(prefs))
        day.use(prefs, reset=False)
        d.shell(f"ime enable {driver.keyboard_of(d.shell('ime list -a -s'))}; "
                f"ime set {driver.keyboard_of(d.shell('ime list -a -s'))}")

    for kind, prefs in (("shuangpin", SHUANGPIN), ("nine", NINE), ("quanpin", {})):
        s = day.use(prefs, reset=kind == "shuangpin")
        if kind != "shuangpin":
            day.step(f"switch-to-{kind}", lambda: switch(prefs))
        s = day.session
        day.step(f"{kind}-typing", typing(kind, f"{kind}-portrait"))
        switch_away(day, kind, prefs)

        def rotated():
            day.open("multiline")
            turn(day, True)
            try:
                day.session.shot(f"{kind}-landscape")
                day.session._nodes = {}
                day.say(*words[kind][0])
            finally:
                turn(day, False)
            day.say(*words[kind][1], words[kind][0][1])
        day.step(f"{kind}-rotate-and-back", rotated)

        def one_hand():
            day.open("multiline")
            day.session.menu_item("单手模式")
            time.sleep(2)
            day.session.shot(f"{kind}-one-hand")
            stored = day.session.pref("android.one_handed")
            day.open("multiline")
            day.session._nodes = {}
            try:
                day.say(*words[kind][0])
            finally:
                day.session.menu_item("单手模式")
                time.sleep(2)
                day.session._nodes = {}
            day.say(*words[kind][1], words[kind][0][1])
            return {"one_handed": stored, "after": day.session.pref("android.one_handed")}
        day.step(f"{kind}-one-hand", one_hand)


# 场景五：重度使用

def heavy(day):
    s = day.use()
    phrases = [("nihao", "你好"), ("jintian", "今天"), ("mingtian", "明天"), ("gongzuo", "工作"), ("gongsi", "公司"),
               ("kaihui", "开会"), ("xiawu", "下午"), ("wanshang", "晚上"), ("chifan", "吃饭"), ("zhidao", "知道"),
               ("keyi", "可以"), ("meiyou", "没有"), ("shenme", "什么"), ("shijian", "时间"), ("huilai", "回来"),
               ("women", "我们"), ("tamen", "他们"), ("xianzai", "现在"), ("yijing", "已经"), ("yinwei", "因为")]
    others = ("shi", "yi", "ji", "li", "zhu", "fu", "qi", "xi")
    latencies, memory, wrong = [], [], []

    def pss():
        out = day.device.shell(f"dumpsys meminfo {APP}")
        found = re.search(r"TOTAL PSS:\s+(\d+)", out) or re.search(r"TOTAL\s+(\d+)", out)
        return int(found.group(1)) if found else None

    def pid():
        return day.device.shell(f"pidof {APP}", check=False).strip()

    def marathon():
        day.open("multiline")
        started, minute, words, first_pid = time.monotonic(), -1, 0, pid()
        rects = None
        while time.monotonic() - started < 600:
            elapsed = int((time.monotonic() - started) / 60)
            if elapsed != minute:
                minute = elapsed
                memory.append({"minute": minute, "pss_kb": pss(), "pid": pid(), "words": words})
                print(f"MEM {memory[-1]}", flush=True)
                day.open("multiline")
                rects = None
            # 每第 7 个词故意选第二候选。学习会把它排到首位，所以用另一组不参与首选核对的编码
            pick = words % 7 == 6
            keys, text = (others[words % len(others)], None) if pick else phrases[words % len(phrases)]
            before = s.result()["committed"]
            if rects is None:
                rects = keyboard.key_rects("qwerty", s.bounds("keyboard_view", refresh=True), s.density())
            for key in keys:
                state = s.result()
                sent = time.monotonic()
                s.tap_xy(keyboard.center(rects[key]))
                while s.result() == state and time.monotonic() - sent < 5:
                    pass
                latencies.append(round((time.monotonic() - sent) * 1000))
            if pick:
                s.candidate(1)
                time.sleep(0.5)
                after = s.result()
                if after["preedit"] or len(after["committed"]) <= len(before):
                    wrong.append({"word": words, "keys": keys, "error": f"second choice did not commit: {after}"})
            else:
                s.tap_xy(keyboard.center(rects["space"]))
                try:
                    day.expect(before + text, preedit=None, seconds=6)
                except AssertionError as error:
                    wrong.append({"word": words, "keys": keys, "error": str(error)[:200]})
                    s.shot(f"heavy-wrong-{len(wrong)}")
                    day.open("multiline")
                    rects = None
            words += 1
        ordered = sorted(latencies)
        at = lambda q: ordered[min(len(ordered) - 1, int(q * len(ordered)))]
        summary = {"words": words, "keys": len(latencies), "ms_p50": at(0.5), "ms_p95": at(0.95),
                   "ms_p99": at(0.99), "ms_max": ordered[-1], "over_1s": sum(x > 1000 for x in ordered),
                   "first_minute_p50": sorted(latencies[:200])[100], "last_p50": sorted(latencies[-200:])[100],
                   "memory": memory, "first_choice_wrong": len(wrong), "wrong": wrong[:30],
                   "same_process": pid() == first_pid}
        assert not wrong, json.dumps(summary, ensure_ascii=False)
        return summary

    def baseline():
        """同样的取数办法，只读两次编辑框要花多久；按键耗时里含这一段。"""
        day.open()
        spent = []
        for _ in range(20):
            sent = time.monotonic()
            s.result()
            spent.append(round((time.monotonic() - sent) * 1000))
        return {"read_ms_p50": sorted(spent)[10]}

    day.step("measurement-baseline", baseline)
    day.step("ten-minutes", marathon)
    (day.out / "latencies.json").write_text(json.dumps(latencies), "utf-8")


# 单独查转屏丢焦点：只记录，不判红绿

PAGES = ("multiline", "multiline_scroll", "multiline_bar")


def rotate(day, prefs, keyboards, trips=10):
    """竖屏弹出键盘后转横屏，记编辑框还有没有焦点、键盘在不在。

    三种页面：编辑框直接排在标题下（原样）、放进 ScrollView（不会被压成零高）、钉在底部（像聊天输入条）。"""
    d = day.device
    day.use(prefs)
    ours = d.shell("settings get secure default_input_method").strip()
    system = next(name for name in d.shell("ime list -a -s").split() if not name.startswith(APP + "/"))

    def turn_to(value):
        d.shell(f"settings put system accelerometer_rotation 0; settings put system user_rotation {value}")
        d.shell(f"wm set-user-rotation lock {value}", check=False)
        d.shell(f"wm user-rotation lock {value}", check=False)

    def width_is(landscape, keyboard=False):
        def probe():
            state = day.session.state()
            return state and (state["width"] > state["height"]) == landscape and (state["imeVisible"] or not keyboard)
        return probe

    def trip(page, label):
        def run():
            turn_to(0)
            time.sleep(2)
            day.session.start_page(page)
            driver.wait_for("keyboard before rotating", width_is(False, keyboard=True), 60)
            time.sleep(2)
            turn_to(1)
            driver.wait_for("rotation", width_is(True), 30)
            time.sleep(5)
            state = day.session.state()
            shown = re.search(r"mInputShown=(\w+)", d.shell("dumpsys input_method"))
            seen = {"at": label, "editor_focused": state.get("editorFocused"), "page_sees_keyboard": state["imeVisible"],
                    "system_says_shown": shown and shown.group(1) == "true"}
            print("OBS " + json.dumps(seen), flush=True)
            if not seen["editor_focused"] or label.endswith("-1"):
                day.session.shot(label)
            return seen
        return run

    for who in keyboards:
        name = ours if who == "ours" else system
        d.shell(f"ime enable {name}; ime set {name}")
        print(f"IME {who} {name}", flush=True)
        for page in PAGES:
            for number in range(1, trips + 1):
                day.step(f"{who}-{page}-{number}", trip(page, f"{who}-{page}-{number}"))
            done = [r["result"] for r in day.records if r["ok"] and r["name"].startswith(f"{who}-{page}-")]
            print(f"TALLY {who} {page}: lost focus {sum(not x['editor_focused'] for x in done)} of {len(done)}",
                  flush=True)
    turn_to(0)
    d.shell(f"ime set {ours}")


# 键盘显示着切到系统键盘再切回来，不许崩

LAYOUTS = (("quanpin", {}), ("nine", NINE), ("fourteen", {"keyboard_type": 2}), ("eighteen", {"keyboard_type": 3}),
           ("shuangpin", SHUANGPIN), ("wubi", {"chinese_scheme": 2}), ("zhuyin", {"chinese_scheme": 3}))


def switch_away(day, name, prefs, field="text"):
    def run():
        d = day.device
        d.shell(f"am force-stop {APP}")
        d.run_as("cat > shared_prefs/msime_settings.xml", data=driver.prefs_xml(prefs))
        listed = d.shell("ime list -a -s").split()
        ours = driver.keyboard_of(" ".join(listed))
        system = next(x for x in listed if x != ours)
        d.shell(f"ime enable {ours}; ime set {ours}; ime enable {system}")
        day.session.open(field)
        time.sleep(3)
        day.session.shot(f"switch-{name}")
        d.adb("logcat", "-b", "crash", "-c", check=False)
        d.shell(f"ime set {system}")
        time.sleep(5)
        d.shell(f"ime set {ours}")
        time.sleep(3)
        crashed = day.session.crashes()
        assert not crashed, crashed[:600]
        day.session.open(field)
    day.step(f"switch-away-{name}", run)


def switching(day):
    day.use()
    for name, prefs in LAYOUTS:
        switch_away(day, name, prefs)
    switch_away(day, "numbers", {}, "number_decimal")


SCENARIOS = {"newuser": newuser, "chat": chat, "office": office, "layouts": layouts, "heavy": heavy,
             "switch": switching,
             "rotate-nine": lambda day: rotate(day, NINE, ("ours", "system")),
             "rotate-qwerty": lambda day: rotate(day, {}, ("ours",))}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("scenario", choices=sorted(SCENARIOS))
    parser.add_argument("--apk", required=True)
    parser.add_argument("--out", required=True)
    parser.add_argument("--adb", default="adb")
    parser.add_argument("-s", "--serial", default=os.environ.get("ANDROID_SERIAL"))
    args = parser.parse_args()
    driver.require_owned(args.serial, os.environ)
    out = Path(args.out).resolve()
    out.mkdir(parents=True, exist_ok=True)
    device = driver.Device(args.adb, args.serial)
    device.become_root()
    driver.use_chinese(device)
    device.become_root()
    device.shell("svc power stayon true; settings put global window_animation_scale 0; "
                 "settings put global transition_animation_scale 0; settings put global animator_duration_scale 0")
    driver.settle(device)
    device.adb("install", "--no-incremental", "-r", "-t", str(Path(args.apk).resolve()), timeout=600)
    device.shell("logcat -G 16M")
    day = Day(device, out)
    try:
        SCENARIOS[args.scenario](day)
    except Exception as error:
        traceback.print_exc()
        day.records.append({"name": "scenario-aborted", "ok": False, "error": repr(error)[:900]})
    log = device.adb("logcat", "-b", "all", "-d", check=False, timeout=300).decode(errors="replace")
    (out / "logcat.txt").write_text(log, "utf-8")
    crashed = [line for line in log.splitlines()
               if re.search(r"FATAL EXCEPTION|am_crash|am_anr|ANR in|Fatal signal", line) and "msime" in line.lower()]
    day.records.append({"name": "no-crash-no-anr", "ok": not crashed, "lines": crashed[:20]})
    day.save()
    failed = [r["name"] for r in day.records if not r["ok"]]
    print(f"SUMMARY {args.scenario}: {len(day.records) - len(failed)} ok, {len(failed)} bad: {failed}", flush=True)
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
