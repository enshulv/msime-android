#!/usr/bin/env python3
import argparse
import fnmatch
import json
import os
import sys
import time
import tomllib
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

import driver  # noqa: E402

RETIRED = "./files/dict/*.dict"
PACKED_IN_APK = "assets/dict/"
USERDATA = "./files/userdata/"
JOURNALS = ("journal.prev.tsv", "journal.tsv")
MAY_GROW = ("短语", "上下文次数", "个人次数")
KINDS = ("词", "删除标记", "短语", "固定位置", "上下文次数", "个人次数", "槽位", "次序", "最近选词", "导入来源", "标记",
         "不认识的记录")
STORE_FILES = (USERDATA + "journal*.tsv", USERDATA + "snapshot*.tsv")
KNOWN_RENAME = ("app.msime.android.core.MsimeInputService", "app.msime.android.MSIMEInputService")


def service_class(keyboard):
    if not keyboard:
        return None
    package, _, name = keyboard.partition("/")
    return package + name if name.startswith(".") else name


def format_of(userdata):
    headers = [line.split("\t") for lines in userdata.values() for line in lines if line.startswith("H\t")]
    return max((int(h[2]) for h in headers if len(h) > 2 and h[2].isdigit()), default=1)


def forget_usage(state, word):
    kind, key, text = word
    for name in [n for n in state if n[0] in ("固定位置", "上下文次数") and (n[1], n[3], n[4]) == (kind, key, text)]:
        del state[name]
    if kind == "pinyin":
        state.pop(("个人次数", key, text), None)


def apply(state, record):
    kind, *rest = record.split("\t")
    if kind == "entry":
        word = tuple(rest[:3])
        state[("词", *word)] = (int(rest[3]), rest[5])
        state.pop(("删除标记", *word), None)
    elif kind in ("delete", "remove"):
        word = tuple(rest[:3])
        state.pop(("词", *word), None)
        state.pop(("删除标记", *word), None)
        forget_usage(state, word)
        if kind == "delete":
            state[("删除标记", *word)] = None
    elif kind == "phrase":
        state[("短语", *rest[:2])] = int(rest[2])
    elif kind == "phrase-remove":
        state.pop(("短语", *rest[:2]), None)
    elif kind in ("fix", "count"):
        name = ("固定位置" if kind == "fix" else "上下文次数", *rest[:4])
        value = int(rest[4])
        state.pop(name, None)
        if kind == "fix" and value:
            for other in [n for n in state if n[:3] == name[:3] and state[n] == value]:
                del state[other]
        if value:
            state[name] = value
    elif kind == "personal":
        name = ("个人次数", *rest[:2])
        state.pop(name, None)
        if int(rest[2]) > 0:
            state[name] = int(rest[2])
    elif kind in ("slot", "order"):
        state[("槽位" if kind == "slot" else "次序", *rest[:2])] = rest[2]
    elif kind == "recent":
        state[("最近选词", *rest[:2])] = tuple(rest[2:4])
    elif kind == "source":
        state[("导入来源", rest[0])] = tuple(rest[1:])
    elif kind == "meta":
        state[("标记", rest[0])] = rest[1]
    else:
        state[("不认识的记录", record)] = None


def words(userdata):
    state, covered = {}, 0
    for line in userdata.get("snapshot.tsv", []):
        fields = line.split("\t")
        if fields[0] == "H":
            covered = int(fields[4])
        elif line and fields[0] != "E":
            apply(state, line.rsplit("\t", 1)[0])
    for name in JOURNALS:
        for line in userdata.get(name, []):
            if not line or line.startswith("H\t"):
                continue
            sequence, records = line.rsplit("\t", 1)[0].split("\t", 1)
            if int(sequence) > covered:
                for record in records.split("\x1e"):
                    apply(state, record)
    return state


def lost_words(before, after):
    converted = format_of(after) > format_of(before)
    old, new = words(before), words(after)
    out = []
    for name, value in old.items():
        found = [new[name]] if name in new else []
        if not found and converted and name[0] in ("词", "删除标记"):
            found = [v for k, v in new.items() if k[0] == name[0] and k[2:] == name[2:]]
        item = " ".join(name)
        if not found:
            out.append({"where": "用户词记录", "item": item, "old": value, "new": None})
        elif name[0] == "词":
            weight, origin = value
            kept = [(w, o) for w, o in found if w >= weight and (o == origin or converted
                    and (origin, o) == ("added", "learned"))]
            if not kept:
                out.append({"where": "用户词记录", "item": item, "old": value, "new": found[0]})
        elif found[0] < value if name[0] in MAY_GROW else found[0] != value:
            out.append({"where": "用户词记录", "item": item, "old": value, "new": found[0]})
    return out


def counted_kinds(before, after):
    old, new = words(before), words(after)
    lines = []
    for kind in KINDS:
        had, have = (sum(name[0] == kind for name in state) for state in (old, new))
        lines.append(f"{kind}: 升级前 {had} 条，升级后 {have} 条" + ("" if had else "，本次没造出，未验"))
    return lines


def renamed_keys(contracts=Path(__file__).resolve().parents[2] / "contracts" / "settings"):
    renamed = {"opt_mixed_emoji": "mixed_emoji"}
    for path in sorted(contracts.glob("*.toml")):
        for setting in tomllib.loads(path.read_text(encoding="utf-8")).get("setting", []):
            old = setting.get("migrated_from")
            if old and old != setting.get("storage"):
                renamed[old] = setting["storage"]
    return renamed


def read_userdata(run):
    folder = USERDATA.rstrip("/")
    listing = f"if [ -d {folder} ]; then find {folder} -type f -exec stat -c '%s %y %i %n' {{}} +; fi"

    def stamped():
        return sorted(line for line in run(listing).splitlines() if line.split(" ")[-1].startswith(USERDATA))

    def read():
        before = stamped()
        paths = [line.split(" ")[-1] for line in before]
        contents = {path: run(f"cat '{path}'") for path in paths}
        if stamped() != before:
            raise ValueError("user data changed while it was read")
        return contents

    contents = driver.read_settled(read, dict, USERDATA, lambda: run(f"ls -la {USERDATA}"))
    return {path[len(USERDATA):]: text.replace("\r", "").split("\n") for path, text in contents.items()}


def lost(before, after, renamed=None):
    renamed = renamed or {}
    out = []
    for name, values in before["prefs"].items():
        for key, value in values.items():
            kept = after["prefs"].get(name, {})
            now = kept.get(renamed.get(key, key))
            if now != value:
                out.append({"where": f"shared_prefs/{name}", "item": key, "old": value, "new": now})
    for database, tables in before["databases"].items():
        for table, rows in tables.items():
            have = set(after["databases"].get(database, {}).get(table, []))
            out += [{"where": f"{database}:{table}", "item": row, "old": row, "new": None}
                    for row in rows if row not in have]
    out += lost_words(before.get("userdata", {}), after.get("userdata", {}))
    out += [{"where": "files", "item": name, "old": "present", "new": None}
            for name in before["files"] if name not in after["files"]
            and not any(fnmatch.fnmatch(name, allowed) for allowed in (RETIRED, *STORE_FILES))]
    return out


def shipped_dictionaries(apk):
    with zipfile.ZipFile(apk) as package:
        return sorted("./files/dict/" + name[len(PACKED_IN_APK):] for name in package.namelist()
                      if name.startswith(PACKED_IN_APK) and name.endswith(".msd"))


def unswapped(after, shipped):
    out = [{"where": "新词库没装上", "item": name, "old": None, "new": None}
           for name in shipped if name not in after["files"]]
    return out + [{"where": "旧词库没清掉", "item": name, "old": None, "new": "present"}
                  for name in after["files"] if fnmatch.fnmatch(name, RETIRED)]


def type_on_the_new_version(device, out):
    shots = out / "typing"
    shots.mkdir(parents=True, exist_ok=True)
    session = driver.Session(device, shots, {})
    session.reset(keep=True)
    started = time.monotonic()
    session.open("text")

    def composing():
        session.tap_key("n")
        state = session.result()
        return state and state["preedit"]

    driver.wait_for("a letter reaches the new engine", composing, driver.OPEN_TIMEOUT)
    print(f"升级后首次弹出键盘到字母进组字区: {time.monotonic() - started:.1f} 秒")
    session.shot("composing")


class App:
    def __init__(self, adb, serial, package):
        self.device = driver.Device(adb, serial)
        self.package = package
        self.home = f"/data/data/{package}"

    def adb(self, *args):
        return self.device.adb(*args, timeout=600).decode(errors="replace")

    def keyboard(self):
        return driver.keyboard_of(self.adb("shell", "ime", "list", "-a", "-s"), self.package)

    def default_ime(self):
        return self.adb("shell", "settings", "get", "secure", "default_input_method").strip()

    def snapshot(self):
        driver.become_root(self.adb)
        self.adb("shell", "am", "force-stop", self.package)
        def run(command):
            return self.adb("shell", f"cd {self.home} && {command}")

        found = [line for line in run("find . -type f ! -path './cache/*' ! -path './code_cache/*'").splitlines()
                 if line]
        files = sorted({path.removesuffix(".bak") if path.startswith("./shared_prefs/") else path for path in found})
        prefs, databases = {}, {}
        for path in files:
            if path.startswith("./shared_prefs/") and path.endswith(".xml"):
                root = driver.read_prefs(run, path.removeprefix("./"))
                prefs[Path(path).name] = {
                    n.get("name"): n.get("value", n.text or "|".join(sorted(c.text or "" for c in n))) for n in root}
            elif path.endswith(".db"):
                tables = self.adb("shell", f"sqlite3 '{self.home}/{path}' .tables").split()
                databases[path] = {t: self.adb("shell", f"sqlite3 '{self.home}/{path}' 'select * from \"{t}\"'")
                                   .splitlines() for t in tables}
        return {"files": files, "prefs": prefs, "databases": databases, "userdata": read_userdata(run)}


def main(argv=None):
    parser = argparse.ArgumentParser(description="覆盖安装新包，核对旧包里的数据和默认输入法还在")
    parser.add_argument("--package", required=True)
    parser.add_argument("--new", required=True)
    parser.add_argument("--out", required=True)
    parser.add_argument("--adb", default="adb")
    parser.add_argument("-s", "--serial", default=os.environ.get("ANDROID_SERIAL"))
    args = parser.parse_args(argv)
    try:
        return check(args)
    except driver.Unreachable as error:
        print(f"ERROR: {error}")
        return 1


def check(args):
    driver.require_owned(args.serial, os.environ)
    out = Path(args.out).resolve()
    out.mkdir(parents=True, exist_ok=True)
    app = App(args.adb, args.serial, args.package)
    before = app.snapshot()
    app.adb("shell", "am", "wait-for-broadcast-idle")
    for other in app.adb("shell", "ime", "list", "-a", "-s").split():
        app.adb("shell", "ime", "enable", other)
    ime = app.keyboard()
    if not ime:
        print(f"FAIL: 升级前系统没有列出 {args.package} 的默认输入法候选")
        return 1
    app.adb("shell", "ime", "enable", ime)
    app.adb("shell", "ime", "set", ime)
    set_before = app.default_ime()
    if set_before != ime:
        print(f"FAIL: 升级前默认输入法没能设成 {ime}，读到 {set_before}")
        return 1
    app.adb("install", "-r", "-t", str(Path(args.new).resolve()))
    app.adb("shell", "monkey", "-p", args.package, "-c", "android.intent.category.LAUNCHER", "1")
    time.sleep(20)
    app.adb("shell", "am", "wait-for-broadcast-idle")
    set_after = app.default_ime()
    try:
        type_on_the_new_version(app.device, out)
    except driver.Failure as failure:
        print(f"FAIL: 升级后打不了字: {failure.what}")
        return 1
    after = app.snapshot()
    shipped = shipped_dictionaries(args.new)
    missing = lost(before, after, renamed_keys()) + unswapped(after, shipped)
    installed = app.keyboard()
    renamed = (service_class(ime), service_class(installed)) == KNOWN_RENAME
    if renamed:
        print(f"输入法组件改名 {ime} -> {installed}，系统会清掉默认输入法，按已知例外不计")
    elif installed != ime:
        missing.append({"where": "默认输入法", "item": "组件名", "old": ime, "new": installed})
    elif set_after != ime:
        missing.append({"where": "默认输入法", "item": "default_input_method", "old": ime, "new": set_after})
    for name, value in (("before", before), ("after", after), ("lost", missing)):
        (out / f"{name}.json").write_text(json.dumps(value, ensure_ascii=False, indent=1), encoding="utf-8")
    if not shipped:
        print("FAIL: 新包里没有词库，什么也没核对到")
        return 1
    if not words(before.get("userdata", {})):
        print("FAIL: 旧版里没有用户词记录，什么也没核对到")
        return 1
    if not before["prefs"] and not before["databases"]:
        print("FAIL: 旧版里没有数据，什么也没核对到")
        return 1
    for line in counted_kinds(before.get("userdata", {}), after.get("userdata", {})):
        print(line)
    for item in missing:
        print(f"丢失或改变: {item['where']} {item['item']}")
    print(f"{'PASS' if not missing else 'FAIL'}: 丢失或改变 {len(missing)} 项 -> {out / 'lost.json'}")
    return 1 if missing else 0


if __name__ == "__main__":
    sys.exit(main())
