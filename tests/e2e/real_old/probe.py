#!/usr/bin/env python3
"""用真的已发布安装包做覆盖升级测试：装旧包、在旧版界面里造数据、导出备份、覆盖装本仓的包、逐项核对。

只在 emulator.sh 启动的模拟器上运行。旧包由调用方事先从公开发布页取好并核对过 sha256。这里用本机临时生成的
调试钥匙把旧包和新包重签，重签结果只放在临时目录，不进结果目录。应用编号和本仓不同的旧包（单独版）只造数据
和导出备份，不做覆盖安装。
"""
import argparse
import base64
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
import zipfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

import driver  # noqa: E402

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "personas"))

import pixels  # noqa: E402

NEW_APP = "app.msime.android"
NAMESPACE = "app.msime.android"
PAGE_PACKAGE = driver.PACKAGE
CRASH = re.compile(r"FATAL|AndroidRuntime|SIGSEGV|SIGILL|SIGABRT|ndk_translation|berberis|am_crash|am_anr|am_proc_died"
                   r"|UnsatisfiedLink|INSTALL_FAILED")
CJK = re.compile(r"^[\u3400-\u9fff]+$")
NOT_CANDIDATES = {"展开", "编辑拼写", "收起"}
PIN = "1234"
NAVIGATION = ("首页", "社区", "统计", "我的")
CLIPS = ("e2eclipone", "e2ecliptwo")
STATE = "files/bootstrap/state"
SETTING_FILES = (f"{STATE}/preferences.json", f"{STATE}/android-settings.json", f"{STATE}/keyboard-feedback.json")


def flatten(value, prefix=""):
    if isinstance(value, dict):
        out = {}
        for key, item in value.items():
            out.update(flatten(item, f"{prefix}{key}."))
        return out
    return {prefix[:-1]: value}


class Probe:
    def __init__(self, args):
        self.args = args
        self.out = Path(args.out).resolve()
        self.out.mkdir(parents=True, exist_ok=True)
        self.private = Path(tempfile.mkdtemp())
        self.device = driver.Device(args.adb, args.serial)
        self.summary = {"old": args.label, "steps": {}}
        self.nonce = ""
        self.app = NEW_APP
        self.old_ime = ""
        self.before = {}
        self.made = {}
        self.shots = 0
        self.top_of_keys = 0
        self.zhuyin = "zhuyin" in args.label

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
            try:
                (self.out / f"failed-{name}.inputmethod.txt").write_text(self.sh("dumpsys input_method"), "utf-8")
            except Exception as again:
                print(f"no dumpsys: {again!r}", flush=True)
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

    def read(self, path):
        return self.sh(f"cat /data/data/{self.app}/{path} 2>/dev/null")

    # 安装包

    def build_tools(self):
        return sorted((Path(os.environ["ANDROID_HOME"]) / "build-tools").iterdir(),
                      key=lambda p: [int(n) for n in re.findall(r"\d+", p.name)])[-1]

    def sign_both(self):
        self.app = subprocess.run([str(self.build_tools() / "aapt2"), "dump", "packagename", self.args.old],
                                  check=True, capture_output=True, encoding="utf-8").stdout.strip()
        self.old = self.sign(Path(self.args.old).resolve(), "old.apk")
        self.new = self.sign(Path(self.args.new).resolve(), "new.apk")
        return self.app

    def sign(self, source, name):
        keystore = self.private / "debug.keystore"
        if not keystore.exists():
            subprocess.run(["keytool", "-genkeypair", "-keystore", str(keystore), "-alias", "androiddebugkey",
                            "-storepass", "android", "-keypass", "android", "-keyalg", "RSA", "-keysize", "2048",
                            "-validity", "30", "-dname", "CN=Android Debug"], check=True)
        signed = self.private / name
        subprocess.run([str(self.build_tools() / "apksigner"), "sign", "--ks", str(keystore), "--ks-pass",
                        "pass:android", "--v4-signing-enabled", "false", "--out", str(signed), str(source)], check=True)
        return signed

    def install(self, path, *flags):
        started = time.monotonic()
        out = self.adb("install", "--no-incremental", *flags, str(path), check=False)
        package = self.sh(f"dumpsys package {self.app}")
        facts = {key: re.findall(key + r"=(\S+)", package)[:2]
                 for key in ("primaryCpuAbi", "versionCode", "versionName", "targetSdk")}
        facts.update(output=out.strip()[-300:], seconds=round(time.monotonic() - started, 1))
        if "Success" not in out:
            raise RuntimeError(f"install failed: {facts}")
        return facts

    # 设备与输入法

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
        self.sh(f"locksettings set-pin {PIN}; input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard")
        return driver.settle(self.device)

    def default_ime(self):
        return self.sh("settings get secure default_input_method")

    def listed(self):
        return self.sh("ime list -a -s").split()

    def select_ime(self):
        ime = driver.wait_for("old keyboard listed", lambda: driver.keyboard_of(" ".join(self.listed()), self.app), 60)
        self.sh(f"ime enable {ime}; ime set {ime}")
        current = self.default_ime()
        if current != ime:
            raise RuntimeError(f"default is {current}, not {ime}")
        self.old_ime = ime
        return ime

    def no_ime(self):
        """填表时停掉所有输入法：中文键盘会把 adb 送的字母当拼音组字。调用方用完选回旧版键盘。"""
        for ime in self.sh("ime list -s").split():
            self.sh(f"ime disable {ime}")
        return self.default_ime()

    def type_field(self, bounds_of, value):
        """点进输入框、清掉、打入 value，并读回核对；仍在组字就用回车按原样上屏。"""
        self.tap_bounds(bounds_of())
        time.sleep(1)
        self.sh("input keyevent KEYCODE_MOVE_END; input keyevent " + " ".join(["KEYCODE_DEL"] * 24)
                + f"; input text {value}")
        time.sleep(1.5)
        texts = [hint for hint, _ in self.edit_fields()]
        if not any(value in text for text in texts):
            self.sh("input keyevent KEYCODE_ENTER")
            time.sleep(1.5)
            texts = [hint for hint, _ in self.edit_fields()]
        if not any(value in text for text in texts):
            raise RuntimeError(f"typed {value!r}, the fields read {texts}")

    # 测试页

    def unlock(self):
        self.sh("input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard")
        if any("PIN" in label for label, _ in self.labels(package="*")):
            self.sh(f"input text {PIN}; input keyevent KEYCODE_ENTER")
            time.sleep(2)

    def open_page(self, field="text"):
        self.unlock()
        self.nonce = uuid.uuid4().hex[:12]
        self.sh(f"am start -W -f 0x10008000 -n {driver.PAGE} --es field {field} --es nonce {self.nonce}")
        return driver.wait_for("test page with keyboard", lambda: (self.state() or {}).get("imeVisible"), 90)

    def state(self):
        raw = self.sh(f"cat /data/data/{PAGE_PACKAGE}/files/e2e_state.json 2>/dev/null")
        try:
            state = json.loads(raw)
        except ValueError:
            return None
        return state if state.get("nonce") == self.nonce else None

    def text(self):
        state = self.state() or {}
        return {"text": state.get("text"), "composing": state.get("composingStart", -1) >= 0}

    # 旧界面：只按无障碍树里看得到的文字点

    def labels(self, tree=None, package=None):
        found = []
        for node in (self.tree() if tree is None else tree).iter("node"):
            if package != "*" and node.get("package") != (package or self.app):
                continue
            label = node.get("text") or node.get("content-desc")
            if label:
                found.append((label, driver._bounds(node)))
        return found

    def tap_bounds(self, bounds):
        x0, y0, x1, y1 = bounds
        self.sh(f"input tap {(x0 + x1) // 2} {(y0 + y1) // 2}")

    def seek(self, wanted, scrolls=6, contains=False, last=False):
        found = []
        for attempt in range(scrolls + 1):
            found = self.labels()
            # 底部导航栏盖住页面最下面一截；被盖住的按钮要先滚上来，否则点到的是导航栏
            hits = [b for label, b in found if (wanted in label if contains else label == wanted)
                    and (wanted in NAVIGATION or b[3] <= 2120 or not self.navigation_shown(found))]
            if hits:
                return hits[-1] if last else hits[0]
            if attempt < scrolls:
                self.sh("input swipe 540 1600 540 800 300")
                time.sleep(1)
        raise RuntimeError(f"cannot find {wanted!r}; on screen: {[label for label, _ in found][:40]}")

    def navigation_shown(self, found):
        return any(label == "社区" and b[1] > 2100 for label, b in found)

    def press(self, wanted, **kw):
        self.tap_bounds(self.seek(wanted, **kw))
        time.sleep(1.5)

    def home(self, *path):
        self.sh(f"am start -W -f 0x10008000 -n {self.app}/{NAMESPACE}.home.HomeActivity")
        time.sleep(2)
        for label in path:
            self.press(label)
        self.shots += 1
        self.shot(f"ui-{self.shots:02}")
        self.dump(f"ui-{self.shots:02}")

    def onboarding(self):
        self.home()
        seen = []
        for label in ("跳过", "知道了", "跳过", "知道了"):
            if any(text == label for text, _ in self.labels()):
                self.press(label, scrolls=0)
                seen.append(label)
        return seen

    def authenticate(self):
        time.sleep(3)
        self.shot("authenticate")
        labels = [label for label, _ in self.labels(package="*")]
        self.sh(f"input text {PIN}; input keyevent KEYCODE_ENTER")
        time.sleep(3)
        return labels[:30]

    # 旧键盘

    def key_table(self, wanted):
        def find():
            table = {}
            for label, bounds in self.labels():
                table.setdefault(label.lower(), bounds)
            return table if all(key in table for key in wanted) else None
        return driver.wait_for(f"keys {wanted} on the old keyboard", find, 60)

    def compose(self, keys):
        self.open_page()
        table = self.key_table(sorted(set(keys)))
        for key in keys:
            self.tap_bounds(table[key])
        time.sleep(2)
        self.top_of_keys = min(table[key][1] for key in keys)
        deadline = time.monotonic() + 30
        while not self.zhuyin and not self.candidates() and time.monotonic() < deadline:
            time.sleep(2)

    def candidates(self):
        """按键上方那一排汉字按钮，从左到右；“展开”和“编辑拼写”是按钮不是候选。"""
        found = [(b[1], b[0], label, b) for label, b in self.labels()
                 if b[3] <= self.top_of_keys and CJK.match(label) and label not in NOT_CANDIDATES]
        row = max((c[0] for c in found), default=0)
        return [(label, b) for top, _, label, b in sorted(found) if abs(top - row) < 40]

    def words(self):
        return [label for label, _ in self.candidates()]

    def committed(self, expected):
        def done():
            value = self.text()
            return value if not value["composing"] and value["text"] else None
        value = driver.wait_for("committed text", done, 10)
        if value["text"] != expected:
            raise RuntimeError(f"committed {value['text']!r}, wanted {expected!r}")
        return value["text"]

    def pick_word(self, keys, word, times):
        seen = []
        for attempt in range(8):
            self.compose(keys)
            found = self.candidates()
            if attempt >= times and found and found[0][0] == word:
                break
            seen.append([c[0] for c in found][:5])
            bounds = next((b for label, b in found if label == word), None)
            if not bounds:
                raise RuntimeError(f"{word} is not among {seen[-1]}")
            self.tap_bounds(bounds)
            self.committed(word)
        self.compose(keys)
        order = self.words()[:5]
        self.shot(f"old-{keys}")
        self.made[keys] = order[0]
        return {"before_each_pick": seen, "order_after": order}

    def coin_word(self, keys):
        """词库里没有整词时，旧版给出逐字拼成的候选；上屏一个非首选的，它就成了用户造的词。"""
        self.compose(keys)
        original = self.words()[:5]
        label, bounds = self.candidates()[1]
        self.tap_bounds(bounds)
        self.committed(label)
        self.compose(keys)
        after = self.words()[:5]
        self.made[keys] = label
        if after[:1] != [label]:
            raise RuntimeError(f"coined {label}, but the old keyboard now lists {after}")
        return {"word": label, "originally": original, "after": after}

    def candidate_menu(self, keys, index, *items):
        self.compose(keys)
        found = self.candidates()
        before = [c[0] for c in found]
        word, (x0, y0, x1, y1) = found[index]
        x, y = (x0 + x1) // 2, (y0 + y1) // 2
        self.sh(f"input swipe {x} {y} {x} {y} 1000")
        time.sleep(1.5)
        self.shot(f"menu-{keys}")
        self.dump(f"menu-{keys}")
        menu = [label for label, _ in self.labels()]
        for item in items:
            self.press(item, scrolls=0, contains=True)
        self.compose(keys)
        after = self.words()
        return word, {"word": word, "menu": menu[:12], "before": before[:6], "after": after[:6]}, after

    def pin(self, keys, item):
        word, facts, after = self.candidate_menu(keys, 2, item)
        self.made[keys] = word
        if after[:1] != [word]:
            raise RuntimeError(f"not first after {item}: {facts}")
        return facts

    def delete_word(self, keys):
        word, facts, after = self.candidate_menu(keys, 1, "删除词条", "确认删除")
        self.made["deleted-" + keys] = word
        if word in after:
            raise RuntimeError(f"still listed: {facts}")
        return facts

    def zhuyin_word(self, keys, pick):
        """注音版点“選”才列出候选，选完按“确认”上屏。记下前后用户库的行数。"""
        self.compose(keys)
        composed = self.text()["text"]
        self.press("選", scrolls=0)
        self.shot(f"old-{keys}-choose")
        self.dump(f"old-{keys}-choose")
        found = self.candidates()
        if found:
            label, bounds = found[min(pick, len(found) - 1)]
            self.tap_bounds(bounds)
            time.sleep(1.5)
        else:
            label = None
        self.press("确认", scrolls=0)
        time.sleep(3)
        rows = self.sh(f"find /data/data/{self.app}/files -name 'msime_user.db*'").split()
        return {"composed": composed, "candidates": [c[0] for c in found][:10], "picked": label,
                "committed": self.text(), "user_db": rows}

    # 旧版界面里造数据

    def settings_now(self):
        out = {}
        for path in SETTING_FILES:
            try:
                out.update(flatten(json.loads(self.read(path)), path.rsplit("/", 1)[1] + ":"))
            except ValueError:
                pass
        return out

    def tap_switch(self, label):
        """开关和它的标题是两个节点：点同一行的开关，找不到就点这一行的右端。"""
        _, top, _, bottom = self.seek(label)
        middle = (top + bottom) // 2
        for node in self.tree().iter("node"):
            if node.get("package") == self.app and node.get("checkable") == "true":
                x0, y0, x1, y1 = driver._bounds(node)
                if y0 - 40 <= middle <= y1 + 40 and node.get("class") != "android.widget.RadioButton":
                    self.tap_bounds((x0, y0, x1, y1))
                    break
        else:
            self.tap_bounds((900, top, 1000, bottom))
        time.sleep(1.5)

    def toggle(self, name, *path, authenticate=False):
        before = self.settings_now()
        self.home(*path[:-1])
        self.tap_switch(path[-1])
        if authenticate:
            self.authenticate()
        time.sleep(3)
        self.shot(f"toggle-{name}")
        after = self.settings_now()
        changed = {k: [before.get(k), v] for k, v in after.items()
                   if before.get(k) != v and not k.endswith(":revision")}
        if not changed:
            raise RuntimeError("nothing changed in the settings files")
        self.made["setting-" + name] = changed
        return changed

    def autocorrect_off(self):
        """0.11.0 分成“邻键误触”“字母换位”两项，更早的版本只有一个“拼音纠错”。"""
        try:
            return self.toggle("neighbor", "首页", "输入", "中文", "邻键误触")
        except RuntimeError as error:
            if "cannot find '邻键误触'" not in str(error):
                raise
            return self.toggle("neighbor", "首页", "输入", "中文", "拼音纠错")

    def copy_clips(self):
        self.sh(f"ime set {self.old_ime}")
        self.open_page()
        for text in CLIPS:
            data = json.dumps([{"text": text}]).encode()
            self.adb("shell", f"run-as {PAGE_PACKAGE} sh -c 'cat > files/e2e_clips.tmp && "
                     "mv files/e2e_clips.tmp files/e2e_clips.json'", data=data)
            driver.wait_for("clip copied", lambda: (self.state() or {}).get("pendingClips") == 0, 30)
            time.sleep(3)
            self.open_page()
            time.sleep(2)
        history = self.read("files/MSIME/clipboard_history.json")
        if not all(text in history for text in CLIPS):
            raise RuntimeError(f"old clipboard history is {history[:500]!r}")
        self.made["clips"] = True
        return history[:600]

    def common_phrase(self):
        self.note("ime_while_typing", self.no_ime())
        try:
            self.home("我的", "常用语")
            behind = self.seek("添加")
            self.tap_bounds(behind)
            time.sleep(1.5)
            self.type_field(lambda: self.edit_fields()[0][1], "eecommonphrase")
            self.shot("common-dialog")
            self.dump("common-dialog")
            hits = [b for label, b in self.labels() if label == "添加" and b != behind]
            if not hits:
                raise RuntimeError(f"no dialog button: {[label for label, _ in self.labels()]}")
            self.tap_bounds(hits[-1])
            time.sleep(2)
            stored = self.read(f"{STATE}/CommonPhrases.json")
            if "eecommonphrase" not in stored:
                raise RuntimeError(f"CommonPhrases.json is {stored[:500]!r}")
            self.made["common"] = "eecommonphrase"
            return stored[:500]
        finally:
            self.sh(f"ime enable {self.old_ime}; ime set {self.old_ime}")

    def edit_fields(self):
        out = []
        for node in self.tree().iter("node"):
            if node.get("package") == self.app and node.get("class") == "android.widget.EditText":
                hint = " ".join(filter(None, (node.get("hint"), node.get("text"), node.get("content-desc"))))
                out.append((hint, driver._bounds(node)))
        return out

    def plugin_phrase(self):
        self.no_ime()
        try:
            self.home("首页")
            try:
                self.press("插件")
            except RuntimeError:
                return {"not_applicable": "this version has no plugin page"}
            self.press("新建插件", scrolls=10)
            self.press("短语表")
            wanted = [(("名字", "名称"), "eeplug"), (("编码",), "cjdz"), (("文字",), "eepluginphrase")]
            filled, seen = [], []
            for screen in range(8):
                seen.append([hint for hint, _ in self.edit_fields()])
                self.shot(f"plugin-form-{screen}")
                self.dump(f"plugin-form-{screen}")
                for hints, value in list(wanted):
                    def where():
                        return next((b for hint, b in self.edit_fields()
                                     if any(h in hint for h in hints) and b[3] <= 2120), None)
                    if where():
                        self.type_field(where, value)
                        wanted.remove((hints, value))
                        filled.append(value)
                if not wanted:
                    break
                self.sh("input swipe 540 1500 540 900 300")
                time.sleep(1)
            self.note("plugin_form", {"filled": filled, "hints": seen})
            # 表单自带一条空白短语，已经填在那一条上；不再点“添加一条”，多出的空条会让保存失败
            self.press("保存并安装", scrolls=8)
            time.sleep(3)
            self.shot("plugin-saved")
            self.dump("plugin-saved")

            def plugins():
                return json.loads(self.read(f"{STATE}/preferences.json"))["preferences"].get("plugins")
            def enabled():
                return (plugins() or {}).get("phrase_tables")
            if not enabled():
                self.home("首页", "插件")
                self.press("eeplug", scrolls=10)
                self.press("启用")
            if not enabled():
                raise RuntimeError(f"not enabled: {plugins()}")
            self.made["plugin"] = "eepluginphrase"
            return {"plugins": plugins(), "left": [h for h, _ in wanted]}
        finally:
            self.sh(f"ime enable {self.old_ime}; ime set {self.old_ime}")

    def inject_quick_phrase(self):
        """旧版界面上没有找到往日志库写快捷短语的入口，这一行由脚本直接写进旧库，是人造行。"""
        self.sh(f"am force-stop {self.app}")
        remote = f"/data/data/{self.app}/{STATE}/user/msime_user.db"
        with tempfile.TemporaryDirectory() as folder:
            local = Path(folder) / "msime_user.db"
            self.adb("pull", remote, str(local))
            self.adb("pull", remote + "-wal", str(local) + "-wal", check=False)
            database = sqlite3.connect(local)
            columns = [c[1] for c in database.execute("pragma table_info(user_dictionary_operations)")]
            row = {"dictionary": "quick", "key": "dz", "value": "e2ejournalphrase", "operation": "upsert",
                   "weight": 10, "display": "", "user_inserted": 1, "updated_at": int(time.time())}
            used = [c for c in columns if c in row]
            database.execute(f"insert or replace into user_dictionary_operations({','.join(used)}) "
                             f"values({','.join('?' * len(used))})", [row[c] for c in used])
            database.commit()
            database.execute("pragma wal_checkpoint(truncate)")
            database.close()
            self.adb("push", str(local), remote)
        owner = self.sh(f"stat -c %u:%g /data/data/{self.app}")
        self.sh(f"rm -f {remote}-wal {remote}-shm; chown {owner} {remote}; chmod 600 {remote}; restorecon {remote}")
        self.select_ime()
        self.made["quick"] = "e2ejournalphrase"
        return columns

    def keyboard_on_page(self):
        self.sh(f"ime enable {self.old_ime}; ime set {self.old_ime}")
        self.open_page()
        for attempt in range(4):
            deadline = time.monotonic() + 10
            while time.monotonic() < deadline:
                shown = {label for label, _ in self.labels()}
                if "×" in shown:
                    self.press("×", scrolls=0)
                elif "收起" in shown and "更多" not in shown:
                    self.press("收起", scrolls=0)
                elif "更多" in shown:
                    time.sleep(5)
                    if any(label == "更多" for label, _ in self.labels()):
                        return attempt
                time.sleep(1)
            self.shot(f"no-keyboard-{attempt}")
            self.sh("input tap 540 270")
        raise RuntimeError("the old keyboard did not come up on the test page")

    def incognito(self):
        self.note("incognito_keyboard_retries", self.keyboard_on_page())
        if any(label == "收起" for label, _ in self.labels()) and not any(label == "更多" for label, _ in self.labels()):
            self.press("收起", scrolls=0)
        self.press("更多", scrolls=0)
        self.shot("panel")
        self.dump("panel")
        self.press("无痕", scrolls=4, contains=True)
        time.sleep(2)
        self.shot("panel-incognito")
        value = {k: v for k, v in self.settings_now().items() if "incognito" in k}
        if True not in value.values():
            raise RuntimeError(f"incognito not stored: {value}")
        self.made["incognito"] = True
        return value

    def export_backup(self):
        self.sh(f"ime set {self.old_ime}")
        self.sh("touch /data/local/tmp/export-started")
        self.home("我的", "备份与恢复")
        self.press("导出")
        prompt = self.authenticate()
        time.sleep(3)
        self.shot("export-picker")
        self.dump("export-picker")
        for label in ("保存", "SAVE", "Save"):
            hit = next((b for text, b in self.labels(package="*") if text == label), None)
            if hit:
                self.tap_bounds(hit)
                break
        time.sleep(15)
        self.shot("export-done")
        found = [p for p in self.sh("find /sdcard/ -type f -newer /data/local/tmp/export-started").split("\n")
                 if p.endswith(".zip")]
        if not found:
            raise RuntimeError(f"no zip was written; prompt {prompt}")
        target = self.out / "export"
        target.mkdir(exist_ok=True)
        listing = {}
        for path in found:
            local = target / Path(path).name
            self.adb("pull", path, str(local))
            with zipfile.ZipFile(local) as archive:
                listing[local.name] = [(i.filename, i.file_size) for i in archive.infolist()]
        return listing

    # 皮肤与插件包

    def push_download(self, name, data):
        with tempfile.TemporaryDirectory() as folder:
            local = Path(folder) / name
            local.write_bytes(data)
            self.adb("push", str(local), f"/sdcard/Download/{name}")
        self.sh(f"am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/{name}")

    def old_skin(self):
        """旧版里导入两套皮肤（一套带照片），只给深色键盘选上第一套。"""
        self.push_download("e2e-skins.json", pixels.skin_file())
        self.home("首页", "皮肤")
        # “我的”在页首分段控件和底部导航里各有一个，点靠上的那个
        tabs = driver.wait_for("the tab of own skins", lambda: [b for label, b in self.labels() if label == "我的"] or None, 20)
        self.tap_bounds(min(tabs, key=lambda b: b[1]))
        time.sleep(2)
        self.press("深色键盘", scrolls=0)
        self.press("导入皮肤")
        time.sleep(3)
        self.picker_file("e2e-skins.json")
        self.open_in_picker("e2e-skins.json")
        time.sleep(4)
        self.shot("old-skins-imported")
        stored = self.read(f"{STATE}/CustomSkins/library.json")
        if "e2eskin" not in stored:
            raise RuntimeError(f"old library is {stored[:300]!r}; screen {[x for x, _ in self.labels()][:40]}")
        self.press("e2eskin", contains=True)
        time.sleep(3)
        self.shot("old-skin-chosen")
        preferences = self.read(f"{STATE}/preferences.json")
        picked = re.findall(r'"android_keyboard_skin_(light|dark)"\s*:\s*"([^"]*)"', preferences)
        if dict(picked).get("dark", "").split(":")[0] != "design":
            raise RuntimeError(f"the dark side did not take the design: {picked}")
        self.made["skins"] = ["e2eskin", "e2ephoto"]
        return picked

    def old_pack(self):
        """旧版里另从 zip 装一个符号集插件包。"""
        self.push_download("e2e-symbols.zip", pixels.symbol_pack())
        self.home("首页", "插件")
        # 这一行的标题是“从文件导入”，能点的按钮写着“导入 .zip”
        self.press("导入 .zip", scrolls=10)
        time.sleep(3)
        self.picker_file("e2e-symbols.zip")
        self.open_in_picker("e2e-symbols.zip")
        time.sleep(5)
        self.shot("old-symbol-pack")
        files = self.sh(f"cd /data/data/{self.app}/{STATE}/plugins && find . -type f")
        if "e2e-symbols" not in files:
            raise RuntimeError(f"old plugin directory: {files!r}")
        self.made["symbols"] = True
        return files

    SENTENCES = ("womenmingtianjian", "mingtianjian", "jintianxiawukaihui", "qingbawenjianfageiwo")

    def old_sentences(self):
        """同样几句话在旧版键盘上的首选，给新版对照。只组字不上屏。"""
        seen = {}
        for keys in self.SENTENCES:
            self.compose(keys)
            seen[keys] = self.words()[:3]
            self.shot(f"old-sentence-{keys}")
        self.note("old_sentences", seen)
        return seen

    def new_sentences(self, session):
        seen = {}
        for keys in self.SENTENCES:
            session.use_layout("qwerty")
            session._nodes = {}
            session.open("text")
            session.type_keys(list(keys))
            time.sleep(2)
            self.shot(f"new-sentence-{keys}")
            session.tap_key("space")
            time.sleep(2)
            seen[keys] = self.text()["text"]
        self.note("new_sentences", seen)
        return seen

    def screen_labels(self, activity, shot):
        self.sh(f"am start -W -f 0x10008000 -n {self.app}/{NAMESPACE}{activity}")
        time.sleep(4)
        seen = []
        for number in range(8):
            found = [label for label, _ in self.labels()]
            self.shot(f"{shot}-{number}")
            fresh = [label for label in found if label not in seen]
            if not fresh:
                break
            seen += fresh
            self.sh("input swipe 540 1700 540 800 400")
            time.sleep(1)
        print(f"SCREEN {shot}: {json.dumps(seen, ensure_ascii=False)}", flush=True)
        return seen

    def skins_on_page(self, prefix):
        self.sh(f"am start -W -f 0x10008000 -n {self.app}/{NAMESPACE}.home.SkinsActivity")
        time.sleep(4)
        self.press("深色键盘", scrolls=0)
        self.shot(f"{prefix}-skins-dark")
        self.seek("✓ e2eskin")
        self.seek("e2ephoto")
        seen = self.screen_labels(".home.SkinsActivity", f"{prefix}-skins")
        return seen

    def skin_on_keyboard(self, session, prefix):
        seen = {}
        try:
            for mode in ("no", "yes"):
                self.sh(f"cmd uimode night {mode}")
                time.sleep(3)
                session.use_layout("qwerty")
                session._nodes = {}
                session.open("text")
                time.sleep(3)
                session.type_keys(list("nihao"))
                time.sleep(1)
                self.shot(f"{prefix}-keyboard-night-{mode}")
                session._nodes = {}
                area = pixels.region(pixels.screen(self.device), session.bounds("keyboard_view", refresh=True))
                seen[mode] = pixels.share_of(area, pixels.MAGENTA)
                session.tap_key("space")
                time.sleep(2)
        finally:
            self.sh("cmd uimode night no")
        if seen["yes"] < 0.05 or seen["no"] > 0.01:
            raise RuntimeError(f"share of the skin colour by night mode: {seen}")
        return seen

    def packs_on_page(self, prefix):
        seen = self.screen_labels(".home.PacksActivity", f"{prefix}-packs")
        missing = [name for name in ("eeplug", "e2esymbols") if not any(name in label for label in seen)]
        if missing:
            raise RuntimeError(f"not listed {missing}: {seen}")
        return seen

    def symbol_panel(self, session, prefix):
        session.use_layout("qwerty")
        session._nodes = {}
        session.open("text")
        session.menu_item("符号")
        time.sleep(3)
        for _ in range(8):
            found = [label for label, _ in self.labels()]
            if any("e2esymbols" in label for label in found):
                self.shot(f"{prefix}-symbol-panel")
                return found[:30]
            strip = next((driver._bounds(n) for n in self.tree().iter("node")
                          if n.get("class") == "android.widget.HorizontalScrollView"
                          and n.get("package") == self.app and driver._bounds(n)[1] > 1100), None)
            y = (strip[1] + strip[3]) // 2 if strip else 1550
            self.sh(f"input swipe 900 {y} 200 {y} 300")
            time.sleep(1)
        self.shot(f"{prefix}-symbol-panel")
        raise RuntimeError(f"no category of the symbol pack in the panel: {found[:40]}")

    def check_extras(self, session, prefix):
        if "skins" in self.made:
            self.step(f"{prefix}-skin-on-keyboard", lambda: self.skin_on_keyboard(session, prefix))
            self.step(f"{prefix}-skins-page", lambda: self.skins_on_page(prefix))
        if "symbols" in self.made and prefix == "new":
            self.step(f"{prefix}-packs-page", lambda: self.packs_on_page(prefix))
            self.step(f"{prefix}-symbol-panel", lambda: self.symbol_panel(session, prefix))
        if prefix == "new":
            self.step("new-sentences", lambda: self.new_sentences(session))
        for name, activity in (("home", ".home.HomeActivity"), ("released-data", ".ime.ReleasedDataActivity")):
            self.step(f"{prefix}-notice-{name}", lambda: self.screen_labels(activity, f"{prefix}-notice-{name}"))

    # 私有目录

    def snapshot(self, label):
        self.sh(f"am force-stop {self.app}")
        home = f"/data/data/{self.app}"
        kept = "! -path './cache/*' ! -path './code_cache/*'"
        hashes = self.sh(f"cd {home} && find . -type f {kept} -exec sha256sum {{}} +")
        (self.out / f"{label}-files.txt").write_text(hashes + "\n", encoding="utf-8")
        self.sh(f"cd {home} && find . -type f {kept} ! -path './files/bootstrap/resources/*' "
                "! -path './files/sound-packs/*' ! -path './files/bootstrap/wordbooks/*' ! -path './files/dict/*' "
                "\\( -size -2000k -o -name 'msime_user.db*' \\) -print0 | xargs -0 tar -cf /data/local/tmp/snap.tar",
                check=True)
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
                    count = database.execute(f'select count(*) from "{table}"').fetchone()[0]
                    if count:
                        rows = database.execute(f'select * from "{table}" limit 60').fetchall()
                        content[table] = {"columns": [c[1] for c in database.execute(f'pragma table_info("{table}")')],
                                          "count": count, "rows": [[repr(v) if isinstance(v, bytes) else v
                                                                    for v in row] for row in rows]}
                database.close()
                self.note(f"userdb-{label}", content)
            for path in Path(folder).rglob("*"):
                if path.name in ("preferences.json", "android-settings.json", "keyboard-feedback.json",
                                 "CommonPhrases.json", "journal.tsv", "clipboard_history.json") or (
                        path.parent.name == "shared_prefs" and path.suffix == ".xml"):
                    text = path.read_text(errors="replace")[:8000]
                    print(f"FILE {label} {path.relative_to(folder)}: {text}", flush=True)

    # 覆盖升级与核对

    def upgrade(self):
        for other in self.listed():
            self.sh(f"ime enable {other}")
        self.before = self.snapshot("before")
        # 停掉应用会让系统清掉默认输入法，所以停完重新选一次再装
        self.select_ime()
        self.note("ime_before", self.default_ime())
        if self.args.kill:
            self.start_killer()
        facts = self.install(self.new, "-r", "--abi", self.args.new_abi)
        if self.args.kill:
            self.note("killed", self.kill_while_migrating())
        self.sh("am wait-for-broadcast-idle")
        time.sleep(5)
        self.note("ime_after_install", {"default": self.default_ime(), "old": self.old_ime,
                                        "listed": driver.keyboard_of(" ".join(self.listed()), self.app)})
        return facts

    def start_killer(self):
        """在设备上后台盯着应用进程：装包后出现的头三个进程，分别在 0、0.1、0.3 秒后杀掉。

        装包命令返回时迁移可能早已做完，所以不能等它返回再杀。每杀一次记下当时写好了哪几个完成标记。
        """
        marker = f"/data/data/{self.app}/shared_prefs/msime_upgrade.xml"
        script = f"""old=; n=0; end=$(($(date +%s)+180)); before=$(pm path {NEW_APP})
while [ $n -lt 3 ] && [ $(date +%s) -lt $end ]; do
  p=$(pidof {NEW_APP})
  # 只杀新包起来的进程：安装目录换了才算
  if [ -n "$p" ] && [ "$p" != "$old" ] && [ "$(pm path {NEW_APP})" != "$before" ]; then
    case $n in 1) sleep 0.1 ;; 2) sleep 0.3 ;; esac
    echo "kill $p at $(date +%T.%N): $(grep -o 'done_[A-Z_]*' {marker} 2>/dev/null | tr '\\n' ' ')" >> /data/local/tmp/kills.txt
    kill -9 $p; old=$p; n=$((n+1))
  fi
done
"""
        self.adb("shell", "cat > /data/local/tmp/killer.sh", data=script.encode())
        self.sh("am force-stop " + self.app + "; rm -f /data/local/tmp/kills.txt")
        self.select_ime()
        self.sh("nohup sh /data/local/tmp/killer.sh >/dev/null 2>&1 &")

    def kill_while_migrating(self):
        """反复打开键盘让进程起来，供后台脚本去杀；之后的核对照常。"""
        for _ in range(6):
            self.sh(f"ime enable {self.old_ime}; ime set {self.old_ime}")
            self.sh(f"am start -f 0x10008000 -n {driver.PAGE} --es field text --es nonce kill")
            time.sleep(3)
        kills = self.sh("cat /data/local/tmp/kills.txt 2>/dev/null").splitlines()
        self.sh("pkill -f /data/local/tmp/killer.sh")
        self.sh(f"ime enable {self.old_ime}; ime set {self.old_ime}")
        all_done = self.read("shared_prefs/msime_upgrade.xml")
        total = len(re.findall(r'name="done_', all_done))
        interrupted = [line for line in kills if len(re.findall(r"done_", line)) < total]
        return {"kills": kills, "categories_at_the_end": total, "kills_before_migration_finished": len(interrupted)}

    def install_again(self):
        """同一个新包再装一次，数据应当一样。"""
        facts = self.install(self.new, "-r", "--abi", self.args.new_abi)
        self.sh("am wait-for-broadcast-idle")
        time.sleep(5)
        self.sh(f"ime enable {self.old_ime}; ime set {self.old_ime}")
        session = NewSession(self, NEW_APP)
        self.step("again-keyboard-shows", lambda: session.open("text"))
        time.sleep(15)
        self.expect_data(session, "again")
        return facts

    def new_setting(self, name):
        for node in ET.fromstring(self.read("shared_prefs/msime_settings.xml")):
            if node.get("name") == name:
                return node.text if node.tag == "string" else node.get("value")
        return None

    def expect_setting(self, name, wanted):
        actual = self.new_setting(name)
        if actual != wanted:
            raise RuntimeError(f"{name} is {actual!r}, wanted {wanted!r}")
        return actual

    def expect_clips(self):
        stored = []
        for node in ET.fromstring(self.read("shared_prefs/msime_clipboard.xml")):
            for line in (node.text or "").split():
                try:
                    stored.append(base64.b64decode(line).decode("utf-8", errors="replace"))
                except ValueError:
                    pass
        missing = [text for text in CLIPS if not any(text in entry for entry in stored)]
        if missing:
            raise RuntimeError(f"missing {missing}; history {stored}")
        return stored

    def expect_phrase(self, code, text):
        journal = self.read("files/userdata/journal.tsv")
        wanted = f"phrase\t{code}\t{text}\t"
        if wanted not in journal:
            raise RuntimeError(f"no {wanted!r} in the journal")
        return wanted

    def expect_deleted(self, session, keys, word):
        journal = self.read("files/userdata/journal.tsv")
        if not re.search(rf"delete\tpinyin\t\S+\t{word}\t", journal):
            raise RuntimeError(f"no delete record for {word} in the journal")
        session.use_layout("qwerty")
        session.open("text")
        session.type_keys(list(keys))
        time.sleep(2)
        self.shot(f"after-{keys}")
        session.candidate(1)
        time.sleep(3)
        second = self.text()["text"]
        if second == word:
            raise RuntimeError(f"{word} is still the second candidate of {keys}")
        return {"second_candidate": second}

    def expect_typed(self, session, keys, wanted):
        session.use_layout("qwerty")
        session.open("text")
        session.type_keys(list(keys))
        time.sleep(2)
        self.shot(f"after-{keys}")
        session.tap_key("space")
        time.sleep(3)
        actual = self.text()["text"]
        if actual != wanted:
            raise RuntimeError(f"typed {keys!r}, got {actual!r}, wanted {wanted!r}")
        return actual

    def verify(self):
        session = NewSession(self, NEW_APP)
        self.step("new-keyboard-shows", lambda: self.first_show(session))
        time.sleep(45)
        self.shot("new-keyboard")
        self.note("ime_after_upgrade", self.default_ime())
        self.expect_data(session, "new")
        if self.args.extras:
            self.check_extras(session, "new")
        self.note("ime_final", self.default_ime())
        after = self.snapshot("after")
        changed = sorted(p for p, h in self.before.items() if p in after and after[p] != h)
        gone = sorted(p for p in self.before if p not in after)
        self.note("old_files", {"before": len(self.before), "changed": changed[:80], "gone": gone[:80]})

    def expect_data(self, session, prefix):
        made = self.made
        for keys, value in list(made.items()):
            if keys in ("shijie", "longmiaoshan", "gongshi", "yiyi"):
                self.step(f"{prefix}-{keys}", lambda: self.expect_typed(session, keys, value))
            if keys.startswith("deleted-"):
                self.step(f"{prefix}-{keys}", lambda: self.expect_deleted(session, keys.split("-")[1], value))
        phrases = [(name, code) for name, code in (("common", "cyy"), ("quick", "dz"), ("plugin", "cjdz"))
                   if name in made and (name != "plugin" or prefix != "imported")]
        # 插件短语表整包进“我的插件”，不写进用户短语（docs/features/upgrade.md），只核打得出
        own = [(name, code) for name, code in phrases if name != "plugin"]
        for name, code in own:
            self.step(f"{prefix}-{name}-phrase", lambda: self.expect_phrase(code, made[name]))
        # 进了日志库还不够：用户要在词库页看得见、在键盘上打得出
        if own:
            self.step(f"{prefix}-phrase-page", lambda: self.phrases_on_page(prefix, [made[n] for n, _ in own]))
        # 旧版总把混入开关默认写成关。带过来过自带编码的短语时升级应打开混入，直接打编码就有；
        # 只有常用语时写关，从功能菜单的快捷短语列出；一条短语都没有时不写（docs/features/upgrade.md）
        coded = any(name != "common" for name, _ in phrases)
        for name, code in phrases:
            if coded:
                self.step(f"{prefix}-{name}-typed", lambda: self.phrase_candidates(session, prefix, code, made[name]))
            else:
                self.step(f"{prefix}-common-from-menu",
                          lambda: self.phrase_candidates(session, prefix, "cy", made[name], menu=True))
        if phrases:
            self.step(f"{prefix}-phrase-switch",
                      lambda: self.expect_setting("quick_phrase_enabled", None if coded else "false"))
        elif prefix != "imported":
            self.step(f"{prefix}-phrase-switch-untouched", lambda: self.expect_setting("quick_phrase_enabled", None))
        if "clips" in made and "incognito" not in made:
            if prefix != "imported":
                self.step(f"{prefix}-clipboard", self.expect_clips)
            self.step(f"{prefix}-clipboard-switch",
                      lambda: self.expect_setting("utility.clipboard_history", "false" if prefix == "imported" else "true"))
        for name, key, wanted in (("vibration", "haptic_mode", "1"), ("popup", "popup_on_key_press", "false")):
            if "setting-" + name in made:
                self.step(f"{prefix}-{name}", lambda: self.expect_setting(key, wanted))
        if "setting-neighbor" in made and (prefix != "imported" or self.backup_has("autocorrect")):
            self.step(f"{prefix}-neighbor", self.expect_autocorrect)
        if "incognito" in made:
            self.step(f"{prefix}-incognito-clipboard",
                      lambda: self.expect_setting("utility.clipboard_history", "false"))
            self.step(f"{prefix}-incognito-learning", lambda: self.expect_setting("opt_learning", "false"))

    def phrases_on_page(self, prefix, texts):
        """从应用首页进“用户词库与快捷短语”，切到“快捷短语”页签。"""
        self.home("用户词库与快捷短语")
        for _ in range(5):
            if any(label == "快捷短语" for label, _ in self.labels()):
                break
            _, top, _, bottom = self.seek("全拼", scrolls=0) if any(
                label == "全拼" for label, _ in self.labels()) else self.seek("日语", scrolls=0)
            self.sh(f"input swipe 950 {(top + bottom) // 2} 100 {(top + bottom) // 2} 300")
            time.sleep(1)
        self.press("快捷短语", scrolls=0)
        time.sleep(3)
        self.shot(f"{prefix}-phrase-page")
        self.dump(f"{prefix}-phrase-page")
        listed = [label for label, _ in self.labels()]
        missing = [text for text in texts if not any(text in label for label in listed)]
        if missing:
            raise RuntimeError(f"not listed {missing}; page reads {listed}")
        return listed

    def phrase_candidates(self, session, prefix, code, text, menu=False):
        """全拼下打编码（menu 时先从功能菜单进快捷短语模式），前五个候选里要有一个上屏这条短语。"""
        offered = []
        for index in range(5):
            session.use_layout("qwerty")
            session.open("text")
            if menu:
                session.menu_item("快捷模式")
                session._tap_node(session.scroll_to("快捷短语 K"))
                session._nodes = {}
                time.sleep(1)
            session.type_keys(list(code))
            time.sleep(2)
            if index == 0:
                self.shot(f"{prefix}-typed-{code}")
            session.candidate(index)
            time.sleep(2)
            offered.append(self.text()["text"])
            if offered[-1] == text:
                return {"candidate": index + 1, "from_menu": menu}
        raise RuntimeError(f"{code} does not offer {text!r}; the first candidates commit {offered}; "
                           f"quick_phrase_enabled={self.new_setting('quick_phrase_enabled')}")

    def backup_has(self, word):
        for path in (self.out / "export").glob("*.zip"):
            with zipfile.ZipFile(path) as archive:
                if any(word in archive.read(name).decode(errors="replace")
                       for name in ("settings.json", "preferences.json") if name in archive.namelist()):
                    return True
        return False

    def expect_autocorrect(self):
        """旧版改掉的每个纠错键，按 docs/features/upgrade.md〈拼音〉的对应表核新键。"""
        names = {"autocorrect_transposition": "autocorrect_transposition",
                 "autocorrect_neighbor": "autocorrect_neighbor",
                 "autocorrect_missing": "autocorrect_deletion", "autocorrect_extra": "autocorrect_insertion"}
        changed = self.made["setting-neighbor"]
        checked = {}
        for old, (_, value) in changed.items():
            new = names.get(old.rsplit(".", 1)[-1])
            if new:
                checked[new] = self.expect_setting(f"quanpin.{new}", str(value).lower())
        if not checked:
            raise RuntimeError(f"no mapping for what the old app changed: {changed}")
        return {"old": changed, "new": checked}

    # 升级后第一次弹键盘

    def stacks(self, label):
        pid = self.sh(f"pidof {NEW_APP}")
        out = [f"pid {pid!r}", self.sh("dumpsys input_method"),
               self.sh(f"cd /data/data/{NEW_APP}/files && ls -l dict dict/.version userdata 2>&1")]
        for one in pid.split():
            out.append(self.sh(f"ps -AT -o PID,TID,STAT,TIME,WCHAN,NAME -p {one}"))
            out.append(self.sh(f"debuggerd -b {one} 2>&1"))
            out.append(self.sh(f"kill -3 {one}; sleep 5; cat $(ls -t /data/anr/* | head -1) 2>&1"))
        (self.out / f"stall-{label}.txt").write_text("\n\n".join(out), encoding="utf-8")
        self.shot(f"stall-{label}")
        self.dump(f"stall-{label}")
        (self.out / f"stall-{label}.logcat.txt").write_text(self.adb("logcat", "-b", "all", "-d", check=False),
                                                           encoding="utf-8")

    def first_show(self, session):
        """打开测试页后每几秒记一次键盘到了哪一步；四十秒还没出工具栏就抓线程栈和日志。"""
        session.start_page("text")
        started = time.monotonic()
        timeline, grabbed = [], []
        while True:
            elapsed = round(time.monotonic() - started, 1)
            state = session.state() or {}
            session._nodes = {}
            toolbar = session.find(driver.ID + "toolbar")
            ready = toolbar is not None and len(toolbar) > 0
            timeline.append({"at": elapsed, "page": bool(state), "imeVisible": state.get("imeVisible"),
                             "toolbar": ready, "pid": self.sh(f"pidof {NEW_APP}")})
            if ready:
                break
            if self.args.watch:
                self.shot(f"watch-{len(timeline):02}")
                for mark in (40, 70, 140):
                    if elapsed >= mark and mark not in grabbed:
                        grabbed.append(mark)
                        self.stacks(str(mark))
            if elapsed > 240:
                self.stacks("end")
                self.note("first_show", timeline)
                raise RuntimeError(f"no toolbar after {elapsed}s: {timeline[-1]}")
            time.sleep(3)
        self.note("first_show", timeline)
        return {"seconds": timeline[-1]["at"]}

    # 备份导入：新版调试包（应用编号带 .dev）与旧版并存

    def import_backup(self):
        zips = sorted((self.out / "export").glob("*.zip"))
        if not zips:
            raise RuntimeError("no backup was exported")
        remote = f"/sdcard/Download/{zips[-1].name}"
        self.adb("push", str(zips[-1]), remote)
        self.sh(f"am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file://{remote}")
        old_app, self.app = self.app, PAGE_PACKAGE
        try:
            self.sh(f"am start -W -f 0x10008000 -n {self.app}/{NAMESPACE}.ime.ReleasedDataActivity")
            time.sleep(3)
            self.shot("import-page-before")
            before = [label for label, _ in self.labels()]
            self.press("导入旧版导出的文件")
            time.sleep(3)
            self.shot("import-picker")
            self.dump("import-picker")
            self.picker_file(zips[-1].name)
            self.note("picker_opened_by", self.open_in_picker(zips[-1].name))
            for attempt in range(6):
                time.sleep(1.5)
                self.shot(f"import-result-{attempt}")
            deadline = time.monotonic() + (60 if self.zhuyin else 240)
            while not self.read("files/userdata/journal.tsv") and time.monotonic() < deadline:
                time.sleep(3)
            time.sleep(20)
            journal = self.read("files/userdata/journal.tsv")
            self.shot("import-page-after")
            self.dump("import-page-after")
            after = [label for label, _ in self.labels()]
            files = self.sh(f"cd /data/data/{self.app} && ls -R files/userdata shared_prefs")
            for path in ("files/userdata/journal.tsv", "shared_prefs/msime_settings.xml",
                         "shared_prefs/msime_clipboard.xml", "shared_prefs/msime_upgrade.xml"):
                (self.out / f"imported-{path.rsplit('/', 1)[1]}").write_text(self.read(path), encoding="utf-8")
            if not journal and not self.zhuyin:
                raise RuntimeError(f"nothing reached the journal; page: {after}; files: {files}")
            return {"page_before": before, "page_after": after, "journal_bytes": len(journal), "files": files}
        finally:
            self.app = old_app

    def picker_shows(self, name):
        return any(label == name for label, _ in self.labels(package="*"))

    def open_in_picker(self, name):
        """逐个换点法，返回第一个让选择器交出文件的那种。安卓 11 的选择器见过对 input tap 毫无反应。"""
        def title():
            return next((b for label, b in self.labels(package="*") if label == name), None)

        def at(dx=None, hold=None):
            bounds = title()
            if not bounds:
                return
            x, y = (bounds[0] + bounds[2]) // 2 if dx is None else dx, (bounds[1] + bounds[3]) // 2
            self.sh(f"input tap {x} {y}" if hold is None else f"input swipe {x} {y} {x} {y} {hold}")

        ways = (("tap the title", lambda: at()),
                ("press the title for 120 ms", lambda: at(hold=120)),
                ("tap the file icon", lambda: at(dx=94)),
                ("tap the empty part of the row", lambda: at(dx=870)),
                ("keyboard focus and enter", lambda: self.sh("input keyevent KEYCODE_TAB KEYCODE_DPAD_DOWN; "
                                                             "input keyevent KEYCODE_ENTER")),
                ("tap the title again", lambda: at()))
        for way, action in ways:
            action()
            time.sleep(4)
            if not self.picker_shows(name):
                return way
            self.shot("picker-after-" + way.replace(" ", "-"))
            self.dump("picker-after-" + way.replace(" ", "-"))
        self.sh("dumpsys window windows > /sdcard/windows.txt; content query --uri content://media/external/file "
                "--projection _display_name:mime_type > /sdcard/media.txt")
        for part in ("windows", "media"):
            (self.out / f"picker-{part}.txt").write_text(self.sh(f"cat /sdcard/{part}.txt"), encoding="utf-8")
        raise RuntimeError(f"the system file picker did not react to: {[way for way, _ in ways]}")

    def old_restore_control(self):
        """对照：旧版自己的恢复页打开同一个系统选择器，点同一个文件，看选不选得中。"""
        zips = sorted((self.out / "export").glob("*.zip"))
        remote = f"/sdcard/Download/{zips[-1].name}"
        self.adb("push", str(zips[-1]), remote)
        self.sh(f"am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file://{remote}")
        self.home("我的", "备份与恢复", "恢复")
        time.sleep(1)
        self.shot("old-restore-page")
        self.dump("old-restore-page")
        page = [label for label, _ in self.labels()]
        button = next((label for label in ("导入备份", "从文件恢复", "选择备份文件", "选择文件", "导入", "恢复备份")
                       if label in page), None)
        if not button:
            raise RuntimeError(f"no import button on the restore page: {page}")
        self.press(button, scrolls=0, last=True)
        time.sleep(5)
        if not self.picker_shows(zips[-1].name):
            self.shot("old-restore-picker")
            raise RuntimeError(f"the picker does not list the file: {[x for x, _ in self.labels(package='*')][:40]}")
        self.shot("old-restore-picker")
        self.dump("old-restore-picker")
        self.tap_bounds(next(b for label, b in self.labels(package="*") if label == zips[-1].name))
        time.sleep(6)
        closed = not self.picker_shows(zips[-1].name)
        self.shot("old-restore-after-tap")
        self.dump("old-restore-after-tap")
        if not closed:
            self.sh("input keyevent KEYCODE_BACK")
        self.sh(f"am force-stop {self.app}")
        self.sh(f"ime enable {self.old_ime}; ime set {self.old_ime}")
        return {"button": button, "one_tap_picks_the_file": closed, "page": page[:30]}

    def picker_file(self, name):
        """系统文件选择器：先在“最近”里找，没有就从侧栏进“下载”。"""
        def find():
            return next((b for label, b in self.labels(package="*") if label == name), None)
        for opener in (None, "显示根目录", "下载"):
            if opener:
                hit = next((b for label, b in self.labels(package="*") if label == opener), None)
                if hit:
                    self.tap_bounds(hit)
                    time.sleep(2)
            if find():
                return find()
        raise RuntimeError(f"{name} is not in the picker: {[label for label, _ in self.labels(package='*')][:40]}")

    def verify_import(self):
        old_app, self.app = self.app, PAGE_PACKAGE
        try:
            session = NewSession(self, PAGE_PACKAGE)
            self.sh(f"ime enable {session.ime}; ime set {session.ime}")
            self.step("imported-keyboard-shows", lambda: session.open("text"))
            time.sleep(20)
            self.expect_data(session, "imported")
            if self.args.extras:
                self.check_extras(session, "imported")
        finally:
            self.app = old_app
            self.sh(f"ime enable {self.old_ime}; ime set {self.old_ime}")

    def logs(self, name):
        log = self.adb("logcat", "-b", "all", "-d", check=False)
        (self.out / f"{name}.logcat.txt").write_text(log, encoding="utf-8")
        lines = [line for line in log.splitlines() if CRASH.search(line) and "msime" in line.lower()]
        self.note(f"crash-lines-{name}", {"count": len(lines), "first": lines[:30]})

    # 旧版界面走查

    def crawl(self, budget=300):
        (self.out / "ui").mkdir(exist_ok=True)
        queue, seen, pages = [["首页"], ["社区"], ["统计"], ["我的"]], set(), 0
        deadline = time.monotonic() + budget
        while queue and time.monotonic() < deadline:
            path = queue.pop(0)
            try:
                self.sh(f"am force-stop {self.app}; am start -W -f 0x10008000 -n "
                        f"{self.app}/{NAMESPACE}.home.HomeActivity")
                time.sleep(2)
                for label in path:
                    self.press(label)
                texts = [label for label, _ in self.labels()]
                signature = tuple(sorted(texts))
                if signature in seen:
                    continue
                seen.add(signature)
                self.shot(f"ui/{pages:03}")
                self.dump(f"ui/{pages:03}")
                print(f"UI {pages:03} {' > '.join(path)}: {json.dumps(texts, ensure_ascii=False)}", flush=True)
                pages += 1
                if len(path) < 2:
                    queue += [path + [t] for t in texts if t not in path and len(t) < 12][:20]
            except Exception as error:
                print(f"UI {path}: {error!r}", flush=True)
        return {"pages": pages, "left": len(queue)}

    # 流程

    def twice(self, action):
        try:
            return action()
        except Exception as error:
            print(f"retrying after {error!r}", flush=True)
            time.sleep(5)
            return action()

    def make_data(self):
        if self.zhuyin:
            for name, keys, pick in (("nihao", "ㄋㄧˇㄏㄠˇ", 0), ("shijie", "ㄕˋㄐㄧㄝˋ", 1),
                                     ("shijie-again", "ㄕˋㄐㄧㄝˋ", 1)):
                self.step(f"old-{name}", lambda: self.zhuyin_word(keys, pick))
            return

        def clipboard_on():
            return self.toggle("clipboard", "我的", "隐私", "本机", "剪贴板历史", authenticate=True)
        if self.args.incognito:
            self.step("old-shijie", lambda: self.twice(lambda: self.pick_word("shijie", "时节", 3)))
            self.made.pop("shijie", None)
            self.step("old-clipboard-on", clipboard_on)
            self.step("old-clips", lambda: self.twice(self.copy_clips))
            self.step("old-incognito", self.incognito)
            return
        self.step("old-shijie", lambda: self.twice(lambda: self.pick_word("shijie", "时节", 3)))
        self.step("old-coined", lambda: self.twice(lambda: self.coin_word("longmiaoshan")))
        self.step("old-pin", lambda: self.twice(lambda: self.pin("gongshi", "固定到首位")))
        self.step("old-promote", lambda: self.twice(lambda: self.pin("yiyi", "优先显示")))
        self.step("old-delete", lambda: self.delete_word("mali"))
        self.step("old-clipboard-on", clipboard_on)
        self.step("old-clips", lambda: self.twice(self.copy_clips))
        self.step("old-vibration", lambda: self.toggle("vibration", "首页", "键盘", "反馈", "按键振动"))
        self.step("old-popup", lambda: self.toggle("popup", "首页", "键盘", "反馈", "按键弹出预览"))
        self.step("old-neighbor", self.autocorrect_off)
        self.step("old-common-phrase", self.common_phrase)
        if self.args.extras:
            self.step("old-skin", self.old_skin)
            self.step("old-pack", self.old_pack)
            self.step("old-sentences", self.old_sentences)
        # 只有常用语的旧机单独一组：这时升级不打开混入，短语从功能菜单列出
        if not self.args.common_only:
            self.step("old-plugin-phrase", self.plugin_phrase)
            self.step("old-quick-phrase", self.inject_quick_phrase)

    def run(self):
        if not self.step("prepare", self.prepare) or not self.step("sign", self.sign_both):
            return
        self.sh("logcat -b all -c; logcat -G 16M")
        self.step("install-test-page",
                  lambda: self.adb("install", "--no-incremental", "-r", "-t", str(Path(self.args.page).resolve())))
        if not self.step("install-old", lambda: self.install(self.old)):
            self.logs("install")
            return
        if not self.step("select-old-ime", self.select_ime):
            return
        self.step("onboarding", self.onboarding)
        self.step("old-keyboard-shows", self.open_page)
        self.shot("old-keyboard")
        self.dump("old-keyboard")
        self.make_data()
        self.step("export-backup", self.export_backup)
        self.note("made", self.made)
        self.logs("old")
        if self.args.picker_control:
            self.step("old-restore-control", self.old_restore_control)
        if self.step("import-backup", self.import_backup):
            self.verify_import()
        self.sh(f"ime enable {self.old_ime}; ime set {self.old_ime}")
        if self.app != NEW_APP:
            self.step("old-private", lambda: len(self.snapshot("before")))
            return
        if self.step("upgrade", self.upgrade):
            self.step("verify", self.verify)
            if self.args.again:
                self.step("install-again", self.install_again)
        self.logs("upgrade")

        def again():
            self.adb("uninstall", self.app, check=False)
            return self.install(self.old)
        if self.args.crawl and self.step("reinstall-old", again) and self.step("reselect", self.select_ime):
            self.step("onboarding-again", self.onboarding)
            self.step("crawl", self.crawl)


class NewSession(driver.Session):
    """新版键盘沿用端到端测试的几何与取景。覆盖安装的那个应用编号不带 .dev，测试页仍在调试包里。"""

    def __init__(self, probe, package):
        driver.PACKAGE = package
        driver.ID = package + ":id/"
        super().__init__(probe.device, probe.out, {})
        self.probe = probe
        self.ime = driver.wait_for("new keyboard listed",
                                   lambda: driver.keyboard_of(" ".join(probe.listed()), package), 60)

    def state(self):
        self.probe.nonce = self.nonce
        return self.probe.state()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--label", required=True, help="旧包的版本与版式，写进结果")
    parser.add_argument("--old", required=True, help="已核对过 sha256 的旧包")
    parser.add_argument("--new", required=True, help="本仓的 release 包（未签名）")
    parser.add_argument("--page", required=True, help="本仓的调试包，只用它的测试页")
    parser.add_argument("--out", required=True)
    parser.add_argument("--extras", action="store_true", help="另造并核皮肤和插件包")
    parser.add_argument("--incognito", action="store_true", help="旧版里开着无痕的那一组")
    parser.add_argument("--crawl", action="store_true")
    parser.add_argument("--kill", action="store_true", help="覆盖安装后迁移途中杀进程")
    parser.add_argument("--again", action="store_true", help="核对完把同一个新包再装一次")
    parser.add_argument("--picker-control", action="store_true", help="另在旧版恢复页点同一个备份文件作对照")
    parser.add_argument("--batch", choices=("wubi", "latin", "habits", "settings"), help="只造并核这一组，见 batch.py")
    parser.add_argument("--common-only", action="store_true", help="旧版里只造常用语，不造带编码的短语")
    parser.add_argument("--watch", action="store_true", help="升级后第一次弹键盘时逐步截图，卡住抓线程栈")
    parser.add_argument("--new-abi", default="arm64-v8a", help="覆盖安装时让系统用新包里的哪一套本机库")
    parser.add_argument("--adb", default="adb")
    parser.add_argument("-s", "--serial", default=os.environ.get("ANDROID_SERIAL"))
    args = parser.parse_args()
    driver.require_owned(args.serial, os.environ)
    if args.batch:
        from batch import Batch
        probe = Batch(args)
    else:
        probe = Probe(args)
    probe.run()
    failed = [name for name, step in probe.summary["steps"].items() if not step["ok"]]
    print(f"SUMMARY failed steps: {failed}", flush=True)
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
