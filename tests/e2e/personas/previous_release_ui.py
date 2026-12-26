#!/usr/bin/env python3
"""在已发布版的界面里造数据，升级前后用同样的手法量用户看得见的结果。

    python3 previous_release_ui.py seed    --user ordinary|heavy --out 目录 -s 设备号
    python3 previous_release_ui.py measure --label old --out 目录 -s 设备号
    python3 upgrade.py prepare --old 旧.apk --new 新.apk --package app.msime.android ...（换包用这一步）
    python3 previous_release_ui.py upgrade --new 目录/new.apk --out 目录 -s 设备号
    python3 previous_release_ui.py measure --label new --out 目录 -s 设备号
    python3 previous_release_ui.py compare 目录

设备上要另装本仓的调试包当测试页（应用编号带 .dev，可与被测应用并存），userdebug 镜像、`adb root`、
`ro.product.cpu.abilist` 含 arm64-v8a。顺序：装旧包并设为默认输入法，seed，measure old，覆盖装新包，
measure new，compare。

量法：经外接键盘按键打拼音，按数字键取当前页第 n 个候选，读测试页里上屏的字。新旧版本用同一手法，
不依赖候选条能否被读到。

界面文字按 0.11.0 整理；更早的版本文字可能不同，找不到控件时报出名字并停下。快捷短语在旧版安卓界面里
没有添加入口、常用语没有批量导入，多出的部分直接写进旧版的数据文件，plan.json 的 `written` 里列明。
"""
import argparse
import json
import re
import sys
import time
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path[:0] = [str(HERE.parent), str(HERE)]

import driver  # noqa: E402
import plan  # noqa: E402
import previous_release as data  # noqa: E402

OLD_SERVICE = "app.msime.android.MSIMEInputService"
HOME = f"{data.PACKAGE}/.home.HomeActivity"
CLEAR_CODE, PAGE_DOWN = "clear", "KEYCODE_PAGE_DOWN"
# 界面上几十条、其余走导入或写入
BY_HAND = {"words": 30, "common_phrases": 5}
PICKS, PAGES = 8, 3
# 旧版开关文字与本仓设置页文字的对应；比较时统一用旧版的文字
SWITCHES = {"记忆新词": "选词调频与用户词库", "剪贴板历史": "记录剪贴板历史", "自动补全成对标点": "成对标点补全"}


class Ui:
    """旧版和新版应用界面与键盘窗口上的控件，按可见文字或无障碍描述找。"""

    def __init__(self, device, shots):
        self.device = device
        self.session = driver.Session(device, shots, {})
        self.session.nonce = ""

    def nodes(self):
        return [n for n in self.session.dump().iter("node") if n.get("package") == data.PACKAGE]

    def find(self, label):
        for node in self.nodes():
            if label in (node.get("text"), node.get("content-desc"), node.get("hint")):
                return node
        return None

    def wait(self, label, scrolls=6):
        for attempt in range(scrolls + 1):
            node = self.find(label)
            if node is not None:
                return node
            if attempt < scrolls:
                self.device.shell("input swipe 540 1600 540 700 300")
                time.sleep(0.5)
        self.session.shot("missing")
        raise RuntimeError(f"界面上找不到「{label}」，截图在 {self.session.shot_dir}")

    def tap(self, label):
        self.session._tap_node(self.wait(label))
        time.sleep(0.6)

    def long_press(self, label):
        x0, y0, x1, y1 = driver._bounds(self.wait(label, scrolls=0))
        self.session.hold(((x0 + x1) / 2, (y0 + y1) / 2))
        time.sleep(0.6)

    def open(self, page=None):
        extra = f" --es msime_open_page {page}" if page else ""
        self.device.shell(f"am start -W -f 0x10008000 -n {HOME}{extra}")
        time.sleep(1.5)


class Typing:
    """测试页加外接键盘：打字、取候选、读上屏。"""

    def __init__(self, device, shots):
        self.device = device
        self.session = driver.Session(device, shots, {})

    def field(self):
        self.session.nonce = f"v{time.monotonic_ns()}"
        self.device.shell(f"am start -W -f 0x10008000 -n {driver.PAGE} --es field multiline "
                          f"--es nonce {self.session.nonce}")
        driver.wait_for("键盘弹出", lambda: (self.session.state() or {}).get("imeVisible"), 60)

    def keys(self, text):
        for char in text:
            name = {" ": "SPACE", "'": "APOSTROPHE", ";": "SEMICOLON"}.get(char, char.upper())
            shift = "KEYCODE_SHIFT_LEFT " if char.isupper() else ""
            self.device.shell(f"input {'keycombination' if shift else 'keyevent'} {shift}KEYCODE_{name}")

    def committed(self):
        time.sleep(0.4)
        return self.session.result()["committed"]

    def clear(self):
        self.device.run_as("cat > files/e2e_command.json", package=driver.HOST,
                           data=json.dumps({"id": time.monotonic_ns(), "clear": True}).encode())
        time.sleep(0.4)

    def pick(self, code, page, index):
        """打出 `code` 后取第 `page` 页（从 0 起）第 `index` 个候选（从 1 起），返回上屏的字。"""
        self.field()
        self.clear()
        self.keys(code)
        for _ in range(page):
            self.device.shell(f"input keyevent {PAGE_DOWN}")
        self.device.shell(f"input keyevent KEYCODE_{index}")
        return self.committed()

    def rank(self, code, word):
        """`word` 在 `code` 下排第几（从 1 起）；前 PAGES 页都没有返回 None。"""
        for page in range(PAGES):
            for index in range(1, PICKS + 1):
                if self.pick(code, page, index) == word:
                    return page * PICKS + index
        return None


def typed(wanted, key):
    """带 `'` 的全拼在这个用户的方案下要按的键。"""
    syllables = key.split("'")
    if wanted["settings"].get("scheme") == "shuangpin":
        profile = wanted["settings"].get("shuangpin_profile", "xiaohe")
        return "".join(map({"xiaohe": plan.xiaohe, "ziranma": plan.ziranma}[profile], syllables))
    return "".join(syllables)


def samples(wanted):
    """升级前后都要量的读音：自造词取首、中、尾各几个，加上置顶和删过的。"""
    words = wanted["words"]
    middle = len(words) // 2
    chosen = words[:3] + words[middle:middle + 3] + words[-3:]
    out = [(typed(wanted, w["key"]), w["word"], "自造词") for w in chosen]
    for kind, label in (("pinned", "置顶"), ("deleted", "删过的词")):
        out += [(typed(wanted, key), word, label) for key, word in (e.split(":") for e in wanted[kind])]
    return out


def differences(wanted, old, new):
    """用户看得见的结果里，升级后变差的每一项。"""
    out = []
    for before, after in zip(old["ranks"], new["ranks"]):
        name = f"{before['kind']} {before['word']}（{before['code']}）"
        if before["kind"] == "删过的词":
            if after["rank"] is not None:
                out.append(f"{name}：删过又出现，第 {after['rank']}")
        elif before["rank"] is None:
            out.append(f"{name}：旧版里就打不出，这一项没有核对到")
        elif after["rank"] is None or after["rank"] > before["rank"]:
            out.append(f"{name}：旧版第 {before['rank']}，新版第 {after['rank']}")
    out += [f"快捷短语 {code} 打不出" for code, text in new["phrases"].items() if text != wanted["quick_phrases"][code]]
    out += [f"剪贴板面板里没有：{text}" for text in old["clipboard"] if text not in new["clipboard"]]
    out += [f"设置页 {label}：旧版 {value}，新版 {new['switches'].get(label)}"
            for label, value in old["switches"].items() if new["switches"].get(label) != value]
    if new["default_ime"] != old["default_ime"]:
        out.append(f"默认输入法变了：{old['default_ime']} -> {new['default_ime']}")
    return out


def add_word(ui, word, key):
    ui.tap("添加词条")
    paste(ui, "词语", word)
    ui.tap("拼音，例如 shui'shan")
    ui.device.shell(f"input text \"{key}\"")
    ui.tap("添加")


def paste(ui, field, text):
    """adb 打不出汉字：让测试页放进剪贴板，再回到原界面粘贴。"""
    typing = Typing(ui.device, ui.session.shot_dir)
    typing.field()
    typing.session.copy([text])
    ui.device.shell("input keyevent KEYCODE_BACK; input keyevent KEYCODE_BACK")
    ui.tap(field)
    ui.device.shell("input keyevent KEYCODE_PASTE")
    time.sleep(0.3)


def skip_onboarding(ui):
    ui.open()
    for label in ("跳过", "稍后再说", "开始使用"):
        if ui.find(label) is not None:
            ui.tap(label)


def set_settings(ui, settings):
    """在旧版设置页上把这个用户改过的项改出来。"""
    if settings.get("scheme") == "shuangpin":
        ui.open("SHUANGPIN_CUSTOM")
        ui.tap({"xiaohe": "小鹤双拼", "ziranma": "自然码双拼"}[settings.get("shuangpin_profile", "xiaohe")])
    if settings.get("fuzzy_pinyin", {}).get("enabled"):
        ui.open("FUZZY_PINYIN")
        for rule in settings["fuzzy_pinyin"]["rules"]:
            ui.tap(rule.replace("-", " ↔ "))
        ui.tap("启用模糊音")
    if settings.get("paired_punctuation") is False:
        ui.open("EXPRESSION")
        ui.tap("自动补全成对标点")
    if settings.get("clipboard_history"):
        ui.open("PRIVACY")
        ui.tap("剪贴板历史")


def seed(ui, typing, wanted, out):
    device = ui.device
    words = wanted["words"]
    hand, bulk = words[:BY_HAND["words"]], words[BY_HAND["words"]:]

    skip_onboarding(ui)
    set_settings(ui, wanted["settings"])
    typing.field()
    typing.session.copy(wanted["clipboard"])

    ui.open("LEXICON")
    ui.tap("拼音词库")
    for entry in hand:
        add_word(ui, entry["word"], entry["key"])
    if bulk:
        listing = out / "words.txt"
        listing.write_text("".join(f"{w['word']}\t{w['key']}\n" for w in bulk), encoding="utf-8", newline="\n")
        device.adb("push", str(listing), "/sdcard/Download/words.txt")
        ui.open("LEXICON")
        for label in ("管理", "导入词库", "文本文件（.txt，或 Gboard 导出的 .zip）", "words.txt", "导入"):
            ui.tap(label)
        ui.session.shot("imported")

    ui.open("PHRASES")
    for text in wanted["common_phrases"][:BY_HAND["common_phrases"]]:
        ui.tap("添加")
        paste(ui, "输入常用语", text)
        ui.tap("添加")

    for entry in wanted["pinned"] + wanted["deleted"]:
        key, word = entry.split(":")
        typing.field()
        typing.clear()
        typing.keys(typed(wanted, key))
        ui.long_press(word)
        if entry in wanted["pinned"]:
            ui.tap("固定到首位")
        else:
            ui.tap("删除词条…")
            ui.tap("确认删除此词条")

    # 导入的词库在键盘每次收起后分批写进词库：反复收起弹出，直到写完
    for _ in range(60 if bulk else 1):
        typing.field()
        device.shell("input keyevent KEYCODE_BACK")
        time.sleep(3)
    write_rest(device, wanted)


def write_rest(device, wanted):
    """界面上没有入口的部分，按旧版自己的格式写进去。"""
    home = f"/data/data/{data.PACKAGE}/{data.STATE}"
    device.adb("root")
    device.adb("wait-for-device")
    device.shell(f"am force-stop {data.PACKAGE}")
    quote = lambda text: text.replace("'", "''")
    statements = "".join(
        "INSERT OR REPLACE INTO user_dictionary_operations(dictionary,key,value,operation,weight,user_inserted) "
        f"VALUES('quick','{quote(code)}','{quote(text)}','upsert',10,1);"
        for code, text in wanted["quick_phrases"].items())
    device.shell(f"sqlite3 {home}/user/msime_user.db", data=statements.encode())
    path = f"{home}/CommonPhrases.json"
    document = json.loads(device.shell(f"cat {path}"))
    have = {p["text"] for p in document["phrases"]}
    template = document["phrases"][0]
    for number, text in enumerate(wanted["common_phrases"]):
        if text not in have:
            document["phrases"].append(dict(template, id=f"00000000-0000-4000-8000-{number:012}", text=text))
    device.shell(f"cat > {path}", data=json.dumps(document, ensure_ascii=False).encode())


def rows_checked(ui, wanted, found):
    nodes = ui.nodes()
    labels = [(driver._bounds(n), n.get("text")) for n in nodes if n.get("text") in wanted]
    for node in nodes:
        if node.get("checkable") != "true":
            continue
        top, bottom = driver._bounds(node)[1], driver._bounds(node)[3]
        for bounds, name in labels:
            if bounds[1] < bottom and bounds[3] > top:
                found[wanted[name]] = node.get("checked")


def switches(ui, typing, label):
    """设置页上各开关的状态。旧版分页打开；本仓的设置从键盘工具栏进，是一整页。"""
    old = label == "old"
    wanted = {(name if old else SWITCHES[name]): name for name in SWITCHES}
    found = {}
    for page in ("PRIVACY", "TYPING", "EXPRESSION", "LEXICON") if old else (None,):
        if old:
            ui.open(page)
        else:
            typing.field()
            typing.session.wait_ready()
            typing.session.toolbar("settings")
        for _ in range(5 if old else 30):
            rows_checked(ui, wanted, found)
            if len(found) == len(SWITCHES):
                return found
            ui.device.shell("input swipe 540 1600 540 700 300")
            time.sleep(0.5)
        ui.session.shot(f"{label}-settings-{page or 'all'}")
    return found


def measure(ui, typing, wanted, label):
    result = {"default_ime": ui.device.shell("settings get secure default_input_method").strip()}
    result["ranks"] = [{"code": code, "word": word, "kind": kind, "rank": typing.rank(code, word)}
                       for code, word, kind in samples(wanted)]
    codes = list(wanted["quick_phrases"])
    result["phrases"] = {}
    if label == "new":
        for code in codes[:3] + codes[-3:]:
            typing.field()
            typing.clear()
            typing.keys("K" + code + " ")
            result["phrases"][code] = typing.committed()
    typing.field()
    if label == "new":
        typing.session.wait_ready()
    ui.tap("剪贴板")
    result["clipboard"] = [n.get("text") for n in ui.nodes() if n.get("text") in wanted["clipboard"]]
    ui.session.shot(f"{label}-clipboard")
    result["switches"] = switches(ui, typing, label)
    return result


def first_key(device, typing):
    """升级后第一次弹键盘到能打出字，单独计时（秒）。"""
    start = time.monotonic()
    typing.field()
    shown = time.monotonic() - start
    typing.keys("n")
    driver.wait_for("第一个字母进组字区", lambda: (typing.session.result() or {}).get("preedit"), 60)
    return {"keyboard_shown_s": round(shown, 1), "first_letter_s": round(time.monotonic() - start, 1)}


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("command", choices=("seed", "measure", "upgrade", "compare"))
    parser.add_argument("directory", nargs="?")
    parser.add_argument("--user", choices=("ordinary", "heavy"), default="ordinary")
    parser.add_argument("--seed", type=int, default=20261225)
    parser.add_argument("--label", choices=("old", "new"))
    parser.add_argument("--new")
    parser.add_argument("--out")
    parser.add_argument("--adb", default="adb")
    parser.add_argument("-s", "--serial")
    args = parser.parse_args(argv)
    out = Path(args.out or args.directory).resolve()
    out.mkdir(parents=True, exist_ok=True)
    plan_file = out / "plan.json"
    if args.command == "compare":
        wanted, old, new = (json.loads((out / f"{n}.json").read_text(encoding="utf-8"))
                            for n in ("plan", "old", "new"))
        found = differences(wanted, old, new)
        print("\n".join(found))
        print(f"{'PASS' if not found else 'FAIL'}: {len(found)} 项")
        return 1 if found else 0

    device = driver.Device(args.adb, args.serial)
    abis = device.shell("getprop ro.product.cpu.abilist")
    if "arm64-v8a" not in abis:
        sys.exit(f"不支持：设备的 abilist 是 {abis.strip()}，已发布版只有 arm64-v8a")
    driver.use_app(data.PACKAGE, OLD_SERVICE)
    keyboard = driver.keyboard_of(device.shell("ime list -a -s"), data.PACKAGE)
    device.shell(f"ime enable {keyboard}; ime set {keyboard}")
    ui, typing = Ui(device, out), Typing(device, out)
    if args.command == "seed":
        wanted = data.plan(args.user, args.seed)
        wanted["written"] = {"quick_phrases": len(wanted["quick_phrases"]),
                             "common_phrases": max(0, len(wanted["common_phrases"]) - BY_HAND["common_phrases"])}
        plan_file.write_text(json.dumps(wanted, ensure_ascii=False, indent=1), encoding="utf-8")
        seed(ui, typing, wanted, out)
        return 0
    wanted = json.loads(plan_file.read_text(encoding="utf-8"))
    if args.command == "upgrade":
        device.adb("install", "-r", args.new, timeout=600)
        timing = first_key(device, typing)
        (out / "first-key.json").write_text(json.dumps(timing), encoding="utf-8")
        print(timing)
        return 0
    result = measure(ui, typing, wanted, args.label)
    (out / f"{args.label}.json").write_text(json.dumps(result, ensure_ascii=False, indent=1), encoding="utf-8")
    return 0


if __name__ == "__main__":
    sys.exit(main())
