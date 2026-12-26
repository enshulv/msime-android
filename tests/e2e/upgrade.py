#!/usr/bin/env python3
import argparse
import fnmatch
import json
import os
import sys
import time
import xml.etree.ElementTree as ET
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

import driver  # noqa: E402

RETIRED = "./files/dict/*.dict"
JOURNAL = "./files/userdata/journal.tsv"


def records(journal):
    return ["\t".join(line.split("\t")[1:-1]) for line in journal if not line.startswith("H\t")]


def lost(before, after):
    out = []
    for name, values in before["prefs"].items():
        for key, value in values.items():
            now = after["prefs"].get(name, {}).get(key)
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


class App:
    def __init__(self, adb, serial, package):
        self.device = driver.Device(adb, serial)
        self.package = package
        self.home = f"/data/data/{package}"

    def adb(self, *args):
        return self.device.adb(*args, timeout=600).decode(errors="replace")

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
    ime = args.package + "/" + driver.IME.split("/", 1)[1]
    before = app.snapshot()
    app.adb("shell", "am", "wait-for-broadcast-idle")
    for other in app.adb("shell", "ime", "list", "-a", "-s").split():
        app.adb("shell", "ime", "enable", other)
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
    after = app.snapshot()
    missing = lost(before, after)
    missing += [{"where": "旧词库没清掉", "item": name, "old": None, "new": "present"}
                for name in after["files"] if fnmatch.fnmatch(name, RETIRED)]
    if set_after != ime:
        missing.append({"where": "默认输入法", "item": "default_input_method", "old": ime, "new": set_after})
    for name, value in (("before", before), ("after", after), ("lost", missing)):
        (out / f"{name}.json").write_text(json.dumps(value, ensure_ascii=False, indent=1), encoding="utf-8")
    if not before["prefs"] and not before["databases"]:
        print("FAIL: 旧版里没有数据，什么也没核对到")
        return 1
    for item in missing:
        print(f"丢失或改变: {item['where']} {item['item']}")
    print(f"{'PASS' if not missing else 'FAIL'}: 丢失或改变 {len(missing)} 项 -> {out / 'lost.json'}")
    return 1 if missing else 0


if __name__ == "__main__":
    sys.exit(main())
