#!/usr/bin/env python3
"""用真的已发布安装包做覆盖升级探查：装旧包、打字、覆盖装本仓的包、核对，最后走一遍旧版界面。

只在 emulator.sh 启动的模拟器上运行。旧包由调用方事先从公开发布页取好并核对过 sha256。这里用本机临时生成的
调试钥匙把旧包和新包重签，重签结果只放在临时目录，不进结果目录。
"""
import argparse
import json
import os
import re
import sqlite3
import subprocess
import sys
import tarfile
import tempfile
import time
import traceback
import uuid
import xml.etree.ElementTree as ET
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

import driver  # noqa: E402

APP = "app.msime.android"
HOME_PAGE = APP + "/app.msime.android.home.HomeActivity"
PAGE_PACKAGE = driver.PACKAGE
CRASH = re.compile(r"FATAL|AndroidRuntime|SIGSEGV|SIGILL|SIGABRT|ndk_translation|berberis|am_crash|am_anr|am_proc_died"
                   r"|UnsatisfiedLink|INSTALL_FAILED")
CJK = re.compile(r"^[\u3400-\u9fff]+$")


class Probe:
    def __init__(self, args):
        self.args = args
        self.out = Path(args.out).resolve()
        self.out.mkdir(parents=True, exist_ok=True)
        self.private = Path(tempfile.mkdtemp())
        self.device = driver.Device(args.adb, args.serial)
        self.summary = {"old": args.label, "steps": {}}
        self.nonce = ""
        self.before = {}

    def note(self, key, value):
        self.summary[key] = value
        print(f"NOTE {key}: {json.dumps(value, ensure_ascii=False)}", flush=True)
        (self.out / "summary.json").write_text(json.dumps(self.summary, ensure_ascii=False, indent=1), encoding="utf-8")

    def step(self, name, action):
        started = time.monotonic()
        print(f"STEP {name}", flush=True)
        try:
            result = {"ok": True, "result": action()}
        except Exception as error:
            traceback.print_exc()
            result = {"ok": False, "error": repr(error)[:1500]}
            self.shot(f"failed-{name}")
            self.dump(f"failed-{name}")
        result["seconds"] = round(time.monotonic() - started, 1)
        self.summary["steps"][name] = result
        self.note("last_step", {name: result})
        return result["ok"]

    def adb(self, *args, **kw):
        return self.device.adb(*args, timeout=kw.pop("timeout", 600), **kw).decode(errors="replace")

    def sh(self, command, check=False):
        return self.adb("shell", command, check=check).strip()

    def shot(self, name):
        try:
            png = self.device.adb("exec-out", "screencap", "-p", check=False)
            (self.out / f"{name}.png").write_bytes(png)
        except Exception as error:
            print(f"no screenshot {name}: {error!r}", flush=True)

    def tree(self):
        out = self.sh("uiautomator dump --windows /sdcard/e2e.xml >/dev/null 2>&1; cat /sdcard/e2e.xml; rm /sdcard/e2e.xml")
        try:
            return ET.fromstring(out[out.index("<?xml"):])
        except (ValueError, ET.ParseError):
            return ET.Element("displays")

    def dump(self, name, tree=None):
        try:
            tree = self.tree() if tree is None else tree
            (self.out / f"{name}.xml").write_bytes(ET.tostring(tree, encoding="utf-8"))
        except Exception as error:
            print(f"no dump {name}: {error!r}", flush=True)

    # 安装包

    def sign_both(self):
        self.old = self.sign(Path(self.args.old).resolve(), "old.apk")
        self.new = self.sign(Path(self.args.new).resolve(), "new.apk")

    def sign(self, source, name):
        keystore = self.private / "debug.keystore"
        if not keystore.exists():
            subprocess.run(["keytool", "-genkeypair", "-keystore", str(keystore), "-alias", "androiddebugkey",
                            "-storepass", "android", "-keypass", "android", "-keyalg", "RSA", "-keysize", "2048",
                            "-validity", "30", "-dname", "CN=Android Debug"], check=True)
        tools = sorted((Path(os.environ["ANDROID_HOME"]) / "build-tools").iterdir(),
                       key=lambda p: [int(n) for n in re.findall(r"\d+", p.name)])[-1]
        signed = self.private / name
        subprocess.run([str(tools / "apksigner"), "sign", "--ks", str(keystore), "--ks-pass", "pass:android",
                        "--out", str(signed), str(source)], check=True)
        return signed

    def install(self, path, *flags):
        started = time.monotonic()
        out = self.adb("install", *flags, str(path), check=False)
        package = self.sh(f"dumpsys package {APP}")
        facts = {key: re.findall(key + r"=(\S+)", package)[:2]
                 for key in ("primaryCpuAbi", "secondaryCpuAbi", "versionCode", "versionName", "targetSdk")}
        facts.update(output=out.strip()[-300:], seconds=round(time.monotonic() - started, 1))
        if "Success" not in out:
            raise RuntimeError(f"install failed: {facts}")
        return facts

    # 设备

    def prepare(self):
        properties = ("ro.product.cpu.abilist", "ro.build.fingerprint", "ro.build.version.sdk",
                      "ro.dalvik.vm.native.bridge")
        self.note("device", {name: self.sh(f"getprop {name}") for name in properties})
        if not self.device.become_root():
            raise RuntimeError("adb root not available")
        driver.use_chinese(self.device)
        self.sh("svc power stayon true; settings put global window_animation_scale 0; "
                "settings put global transition_animation_scale 0; settings put global animator_duration_scale 0; "
                "settings put secure show_ime_with_hard_keyboard 1")
        return driver.settle(self.device)

    def default_ime(self):
        return self.sh("settings get secure default_input_method")

    def keyboard_of(self, package):
        return driver.keyboard_of(self.sh("ime list -a -s"), package)

    def select_ime(self):
        ime = driver.wait_for("old keyboard listed", lambda: self.keyboard_of(APP), 90)
        self.sh(f"ime enable {ime}; ime set {ime}")
        current = self.default_ime()
        if current != ime:
            raise RuntimeError(f"default is {current}, not {ime}")
        return ime

    # 测试页

    def open_page(self, field="text"):
        self.nonce = uuid.uuid4().hex[:12]
        self.sh(f"am start -W -f 0x10008000 -n {driver.PAGE} --es field {field} --es nonce {self.nonce}")
        return driver.wait_for("test page with keyboard", lambda: (self.state() or {}).get("imeVisible"), 180)

    def state(self):
        raw = self.sh(f"cat /data/data/{PAGE_PACKAGE}/files/e2e_state.json 2>/dev/null")
        try:
            state = json.loads(raw)
        except ValueError:
            return None
        return state if state.get("nonce") == self.nonce else None

    def text(self):
        state = self.state() or {}
        return {"text": state.get("text"), "composing": [state.get("composingStart"), state.get("composingEnd")]}

    # 旧键盘：只按无障碍树里看得到的文字点

    def labels(self, tree=None):
        found = []
        for node in (self.tree() if tree is None else tree).iter("node"):
            if node.get("package") != APP:
                continue
            label = node.get("text") or node.get("content-desc")
            if label:
                found.append((label, driver._bounds(node)))
        return found

    def tap_bounds(self, bounds):
        x0, y0, x1, y1 = bounds
        self.sh(f"input tap {(x0 + x1) // 2} {(y0 + y1) // 2}")

    def key_nodes(self, wanted):
        def find():
            table = {}
            for label, bounds in self.labels():
                table.setdefault(label.lower(), bounds)
            return table if all(key in table for key in wanted) else None
        return driver.wait_for(f"keys {wanted} on the old keyboard", find, 150)

    def type_old(self, name, keys, pick):
        """点出 keys，再上屏第 pick 个汉字候选（0 为首选）。返回上屏前后看到的东西。"""
        self.open_page()
        table = self.key_nodes(sorted(set(keys)))
        self.shot(f"{name}-keyboard")
        self.dump(f"{name}-keyboard")
        taps = []
        for key in keys:
            started = time.monotonic()
            self.tap_bounds(table[key])
            taps.append(round(time.monotonic() - started, 2))
        time.sleep(3)
        tree = self.tree()
        self.shot(f"{name}-typed")
        self.dump(f"{name}-typed", tree)
        top_of_keys = min(table[key][1] for key in keys)
        candidates = sorted((b[1], b[0], label, b) for label, b in self.labels(tree)
                            if b[3] <= top_of_keys and label.split() and CJK.match(label.split()[-1]))
        result = {"composing": self.text(), "candidates": [c[2] for c in candidates][:12], "tap_seconds": taps}
        if len(candidates) > pick:
            self.tap_bounds(candidates[pick][3])
            result["picked"] = candidates[pick][2]
        else:
            self.sh("input keyevent KEYCODE_SPACE")
            result["picked"] = "hardware space"
        time.sleep(3)
        result["committed"] = self.text()
        self.shot(f"{name}-committed")
        return result

    def type_hardware(self, letters):
        self.open_page()
        time.sleep(3)
        self.sh(f"input text {letters}")
        time.sleep(3)
        self.shot(f"hardware-{letters}")
        composing = self.text()
        self.sh("input keyevent KEYCODE_SPACE")
        time.sleep(3)
        return {"composing": composing, "committed": self.text()}

    # 私有目录

    def snapshot(self, label):
        self.sh(f"am force-stop {APP}")
        home = f"/data/data/{APP}"
        kept = "! -path './cache/*' ! -path './code_cache/*'"
        hashes = self.sh(f"cd {home} && find . -type f {kept} -exec sha256sum {{}} +")
        (self.out / f"{label}-files.txt").write_text(hashes + "\n", encoding="utf-8")
        self.sh(f"cd {home} && find . -type f -size -16000k {kept} -print0 "
                "| xargs -0 tar -cf /data/local/tmp/snap.tar", check=True)
        archive = self.out / f"{label}-private.tar"
        self.adb("pull", "/data/local/tmp/snap.tar", str(archive))
        self.sh("rm /data/local/tmp/snap.tar")
        self.read_databases(label, archive)
        rows = (line.split(None, 1) for line in hashes.splitlines())
        return {row[1]: row[0] for row in rows if len(row) == 2}

    def read_databases(self, label, archive):
        with tempfile.TemporaryDirectory() as folder, tarfile.open(archive) as tar:
            tar.extractall(folder, filter="data")
            for path in Path(folder).rglob("msime_user.db"):
                database = sqlite3.connect(path)
                tables = [row[0] for row in database.execute("select name from sqlite_master where type='table'")]
                content = {"user_version": database.execute("pragma user_version").fetchone()[0]}
                for table in tables:
                    rows = database.execute(f'select * from "{table}" limit 60').fetchall()
                    content[table] = {"columns": [c[1] for c in database.execute(f'pragma table_info("{table}")')],
                                      "count": database.execute(f'select count(*) from "{table}"').fetchone()[0],
                                      "rows": [[repr(v) if isinstance(v, bytes) else v for v in row] for row in rows]}
                database.close()
                self.note(f"userdb-{label}", content)
            for path in Path(folder).rglob("*"):
                if path.name in ("preferences.json", "android-settings.json", "keyboard-feedback.json") or (
                        path.parent.name == "shared_prefs" and path.suffix == ".xml"):
                    text = path.read_text(errors="replace")[:6000]
                    print(f"FILE {label} {path.relative_to(folder)}: {text}", flush=True)

    # 覆盖升级

    def upgrade(self):
        for other in self.sh("ime list -a -s").split():
            self.sh(f"ime enable {other}")
        ime = self.select_ime()
        self.sh("am wait-for-broadcast-idle")
        self.before = self.snapshot("before")
        if self.default_ime() != ime:
            self.note("ime_cleared_by_force_stop", self.default_ime())
            self.select_ime()
        self.note("ime_before", self.default_ime())
        facts = self.install(self.new, "-r", "--abi", "arm64-v8a")
        self.sh("am wait-for-broadcast-idle")
        time.sleep(5)
        self.note("ime_after_install", {"default": self.default_ime(), "listed": self.keyboard_of(APP), "old": ime})
        return facts

    def verify(self):
        session = NewSession(self)
        self.step("new-keyboard-shows", lambda: session.open("text"))
        self.shot("new-keyboard")
        time.sleep(90)
        self.shot("new-keyboard-90s")
        self.note("ime_after_typing_page", self.default_ime())
        zhuyin = "zhuyin" in self.args.label
        for name, keys, _ in ZHUYIN_WORDS if zhuyin else PINYIN_WORDS:
            def type_word(keys=keys):
                session.use_layout("zhuyin" if zhuyin else "qwerty")
                session.open("text")
                session.type_keys(list(keys))
                time.sleep(2)
                session.tap_key("space")
                time.sleep(3)
                return self.text()
            self.step(f"after-{name}", type_word)
            self.shot(f"after-{name}")
        self.sh(f"monkey -p {APP} -c android.intent.category.LAUNCHER 1")
        time.sleep(20)
        self.shot("new-home")
        self.dump("new-home")
        after = self.snapshot("after")
        changed = sorted(p for p, h in self.before.items() if p in after and after[p] != h)
        gone = sorted(p for p in self.before if p not in after)
        added = sorted(p for p in after if p not in self.before)
        self.note("old_files", {"before": len(self.before), "changed": changed[:80], "gone": gone[:80],
                                "added": added[:80]})
        self.note("ime_final", self.default_ime())

    # 旧版界面走查

    def screen(self):
        tree = self.tree()
        texts, clickable = [], []
        for node in tree.iter("node"):
            if node.get("package") != APP:
                continue
            for value in (node.get("text"), node.get("content-desc")):
                if value:
                    texts.append(value)
            if node.get("clickable") == "true" or node.get("checkable") == "true":
                label = next((n.get("text") or n.get("content-desc") for n in node.iter("node")
                              if n.get("text") or n.get("content-desc")), None)
                if label:
                    clickable.append((label, driver._bounds(node)))
        return tree, texts, clickable

    def walk(self, path):
        self.sh(f"am force-stop {APP}; am start -W -f 0x10008000 -n {HOME_PAGE}")
        time.sleep(2)
        for label in path:
            for _ in range(8):
                _, _, clickable = self.screen()
                hit = next((b for text, b in clickable if text == label), None)
                if hit:
                    self.tap_bounds(hit)
                    time.sleep(2)
                    break
                self.sh("input swipe 540 1700 540 700 300")
                time.sleep(1)
            else:
                raise RuntimeError(f"cannot find {label}")

    def crawl(self, budget=900):
        (self.out / "ui").mkdir(exist_ok=True)
        queue, seen, pages = [[]], set(), []
        deadline = time.monotonic() + budget
        while queue and time.monotonic() < deadline:
            path = queue.pop(0)
            number, texts, labels, last = len(pages), [], [], None
            try:
                self.walk(path)
                for screen in range(7):
                    tree, shown, clickable = self.screen()
                    if shown == last:
                        break
                    last = shown
                    self.dump(f"ui/{number:03}-{screen}", tree)
                    self.shot(f"ui/{number:03}-{screen}")
                    texts += [t for t in shown if t not in texts]
                    labels += [t for t, _ in clickable if t not in labels]
                    self.sh("input swipe 540 1700 540 600 400")
                    time.sleep(1)
            except Exception as error:
                print(f"UI {path}: {error!r}", flush=True)
                continue
            signature = tuple(sorted(texts))
            fresh = signature not in seen
            seen.add(signature)
            pages.append({"number": number, "path": path, "texts": texts})
            print(f"UI {number:03} {' > '.join(path)}: {json.dumps(texts, ensure_ascii=False)}", flush=True)
            (self.out / "ui.json").write_text(json.dumps(pages, ensure_ascii=False, indent=1), encoding="utf-8")
            if fresh and len(path) < 3:
                queue += [path + [label] for label in labels if label not in path and len(label) < 40]
        return {"pages": len(pages), "left": len(queue)}

    def logs(self, name):
        log = self.adb("logcat", "-b", "all", "-d", check=False)
        (self.out / f"{name}.logcat.txt").write_text(log, encoding="utf-8")
        lines = [line for line in log.splitlines() if CRASH.search(line) and "msime" in line.lower()]
        self.note(f"crash-lines-{name}", {"count": len(lines), "first": lines[:30]})

    def run(self):
        if not self.step("prepare", self.prepare) or not self.step("sign", self.sign_both):
            return
        self.sh("logcat -b all -c; logcat -G 16M")
        self.step("install-test-page", lambda: self.adb("install", "-r", "-t", str(Path(self.args.page).resolve())))
        if not self.step("install-old", lambda: self.install(self.old)):
            self.logs("install")
            return
        if not self.step("select-old-ime", self.select_ime):
            return
        self.step("old-keyboard-shows", self.open_page)
        time.sleep(30)
        self.shot("old-keyboard")
        self.dump("old-keyboard")
        for name, keys, pick in ZHUYIN_WORDS if "zhuyin" in self.args.label else PINYIN_WORDS:
            self.step(f"old-{name}", lambda: self.type_old(name, keys, pick))
        self.step("old-hardware", lambda: self.type_hardware("nihao"))
        self.logs("old")
        if self.step("upgrade", self.upgrade):
            self.step("verify", self.verify)
        self.logs("upgrade")
        self.sh("logcat -b all -c")

        def again():
            self.adb("uninstall", APP, check=False)
            return self.install(self.old)
        if self.args.crawl and self.step("reinstall-old", again) and self.step("reselect", self.select_ime):
            self.step("crawl", self.crawl)
            self.logs("crawl")


class NewSession(driver.Session):
    """覆盖安装后的键盘沿用端到端测试的几何与取景，只是应用编号不带 .dev，测试页仍在调试包里。"""

    def __init__(self, probe):
        driver.PACKAGE = APP
        driver.ID = APP + ":id/"
        super().__init__(probe.device, probe.out, {})
        self.probe = probe

    def state(self):
        self.probe.nonce = self.nonce
        return self.probe.state()


PINYIN_WORDS = (("nihao", "nihao", 0), ("shijie", "shijie", 1), ("shijie-again", "shijie", 0))
ZHUYIN_WORDS = (("nihao", "ㄋㄧˇㄏㄠˇ", 0), ("shijie", "ㄕˋㄐㄧㄝˋ", 1), ("shijie-again", "ㄕˋㄐㄧㄝˋ", 0))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--label", required=True, help="旧包的版本与版式，写进结果")
    parser.add_argument("--old", required=True, help="已核对过 sha256 的旧包")
    parser.add_argument("--new", required=True, help="本仓的 release 包（未签名）")
    parser.add_argument("--page", required=True, help="本仓的调试包，只用它的测试页")
    parser.add_argument("--out", required=True)
    parser.add_argument("--crawl", action="store_true")
    parser.add_argument("--adb", default="adb")
    parser.add_argument("-s", "--serial", default=os.environ.get("ANDROID_SERIAL"))
    args = parser.parse_args()
    driver.require_owned(args.serial, os.environ)
    probe = Probe(args)
    probe.run()
    failed = [name for name, step in probe.summary["steps"].items() if not step["ok"]]
    print(f"SUMMARY failed steps: {failed}", flush=True)
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
