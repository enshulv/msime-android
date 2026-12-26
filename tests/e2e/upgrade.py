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
JOURNAL = "./files/userdata/journal.tsv"
KNOWN_RENAME = ("app.msime.android.core.MsimeInputService", "app.msime.android.MSIMEInputService")


def service_class(keyboard):
    if not keyboard:
        return None
    package, _, name = keyboard.partition("/")
    return package + name if name.startswith(".") else name


def records(journal):
    return ["\t".join(line.split("\t")[1:-1]) for line in journal if not line.startswith("H\t")]


def renamed_keys(contracts=Path(__file__).resolve().parents[2] / "contracts" / "settings"):
    renamed = {}
    for path in sorted(contracts.glob("*.toml")):
        for setting in tomllib.loads(path.read_text(encoding="utf-8")).get("setting", []):
            old = setting.get("migrated_from")
            if old and old != setting.get("storage"):
                renamed[old] = setting["storage"]
    return renamed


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
    have = set(records(after.get("journal", [])))
    out += [{"where": "用户词记录", "item": row, "old": row, "new": None}
            for row in records(before.get("journal", [])) if row not in have]
    out += [{"where": "files", "item": name, "old": "present", "new": None}
            for name in before["files"] if name not in after["files"] and not fnmatch.fnmatch(name, RETIRED)]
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
        files = [line for line in self.adb("shell", f"cd {self.home} && find . -type f ! -path './cache/*' "
                                           "! -path './code_cache/*'").splitlines() if line]
        prefs, databases = {}, {}
        for path in files:
            if path.startswith("./shared_prefs/") and path.endswith(".xml"):
                root = ET.fromstring(self.adb("shell", f"cat '{self.home}/{path}'"))
                prefs[Path(path).name] = {
                    n.get("name"): n.get("value", n.text or "|".join(sorted(c.text or "" for c in n))) for n in root}
            elif path.endswith(".db"):
                tables = self.adb("shell", f"sqlite3 '{self.home}/{path}' .tables").split()
                databases[path] = {t: self.adb("shell", f"sqlite3 '{self.home}/{path}' 'select * from \"{t}\"'")
                                   .splitlines() for t in tables}
        journal = self.adb("shell", f"cat '{self.home}/{JOURNAL}'").splitlines() if JOURNAL in files else []
        return {"files": files, "prefs": prefs, "databases": databases, "journal": journal}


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
    if not records(before.get("journal", [])):
        print("FAIL: 旧版里没有用户词记录，什么也没核对到")
        return 1
    if not before["prefs"] and not before["databases"]:
        print("FAIL: 旧版里没有数据，什么也没核对到")
        return 1
    for item in missing:
        print(f"丢失或改变: {item['where']} {item['item']}")
    print(f"{'PASS' if not missing else 'FAIL'}: 丢失或改变 {len(missing)} 项 -> {out / 'lost.json'}")
    return 1 if missing else 0


if __name__ == "__main__":
    sys.exit(main())
