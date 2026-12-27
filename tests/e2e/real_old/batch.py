"""升级第一批：probe.py 没覆盖到的几类，一组一台。旧版里只用界面和按键造，造不出来就如实记未验，不手写旧格式文件。

组：wubi 五笔调频；latin 英文调频；habits 剪贴板置顶、最近使用、按应用记忆；settings 辅助码、键盘皮肤、打字统计。
旧版界面的文字有些是按说明猜的，找不到时那一步会失败并存下截图和界面树。
"""
import base64
import hashlib
import json
import re
import sqlite3
import tempfile
import time
import xml.etree.ElementTree as ET
from pathlib import Path

from probe import CLIPS, NAMESPACE, NEW_APP, PAGE_PACKAGE, STATE, NewSession, Probe, driver

LATIN = re.compile(r"^[A-Za-z]+$")
# 每一台只造、只报自己这几项；汇总见 roundup.py
OWNED = {"wubi": ("wubi",), "latin": ("english-frequency",),
         "habits": ("pinned", "recent-emoji", "recent-symbol", "app-mode"),
         "settings": ("statistics", "helpcode", "skin")}
# 旧版 0.11.0 固定的五笔码表包
WUBI_URL = "https://github.com/metasequoiaime/msime-dictionary/releases/download/dict-v2.1.2/msime-wubi.db"
WUBI_SHA256 = "2e1ff8eaaa4a6dee7fc0947c17c4bf58f5bf5fc5c8a2f87c2ed7ccbf9926b146"
WUBI_SIZE = 142508032


class Batch(Probe):
    # 旧版

    def on_screen(self):
        return [label for label, _ in self.labels()]

    def tap_any(self, *wanted, contains=False):
        found = self.labels()
        for want in wanted:
            for label, bounds in found:
                if (want in label) if contains else (label == want):
                    self.tap_bounds(bounds)
                    time.sleep(2)
                    return label
        raise RuntimeError(f"none of {wanted} on screen: {[label for label, _ in found][:60]}")

    def old_rows(self, dictionary):
        """旧日志库里某个词库的行；拉到本机读副本。"""
        folder = Path(tempfile.mkdtemp())
        base = f"/data/data/{self.app}/{STATE}/user/msime_user.db"
        for suffix in ("", "-wal"):
            self.device.adb("pull", base + suffix, str(folder / f"msime_user.db{suffix}"), check=False)
        if not (folder / "msime_user.db").exists():
            raise RuntimeError("the old app has not created msime_user.db yet")
        database = sqlite3.connect(folder / "msime_user.db")
        try:
            return database.execute("select key, value, operation, user_inserted from user_dictionary_operations "
                                    "where dictionary = ?", (dictionary,)).fetchall()
        finally:
            database.close()

    def old_preferences(self):
        return json.loads(self.read(f"{STATE}/preferences.json"))["preferences"]

    def old_shared(self, name):
        """旧版某个 SharedPreferences 文件的文字；补充平面字符的实体写法一并还原。"""
        raw = self.read(f"shared_prefs/{name}.xml") or ""
        raw = re.sub(r"&#(\d+);", lambda found: chr(int(found.group(1))), raw)
        return raw.encode("utf-16", "surrogatepass").decode("utf-16", "replace")

    def place_wubi_pack(self):
        """模拟器里旧版自己下码表下不完，用 root 把同一个文件放到它下完会放的位置。"""
        table = Path(self.args.wubi).resolve()
        digest = hashlib.sha256(table.read_bytes()).hexdigest()
        self.require(digest == WUBI_SHA256 and table.stat().st_size == WUBI_SIZE, f"wubi pack is {digest}")
        manifest = self.private / "msime-model.json"
        manifest.write_text(json.dumps({"pack": "wubi", "source_commit": "24852caa38e76f316cac69fd3fdba0d428d4d249",
                                        "artifacts": [{"name": "msime-wubi.db", "url": WUBI_URL,
                                                       "sha256": WUBI_SHA256, "size": WUBI_SIZE}]}),
                            encoding="utf-8")
        self.adb("push", str(table), "/data/local/tmp/msime-wubi.db", check=True)
        self.adb("push", str(manifest), "/data/local/tmp/msime-model.json", check=True)
        home = f"/data/data/{self.app}"
        folder = f"{home}/{STATE}/resource-packs/wubi"
        uid = self.sh(f"stat -c %u {home}", check=True)
        self.sh(f"mkdir -p {folder} && mv /data/local/tmp/msime-wubi.db /data/local/tmp/msime-model.json {folder}/ && "
                f"chown -R {uid}:{uid} {home}/{STATE}/resource-packs && restorecon -R {home}/{STATE}", check=True)
        self.note("written-by-test", "wubi: resource-packs/wubi was put in by root, the old app did not download it")
        return self.sh(f"ls -l {folder}")

    def wubi_scheme(self):
        self.home("首页", "输入")
        self.press("语言与方案")
        self.shot("old-scheme-page")
        self.dump("old-scheme-page")
        deadline, steps = time.monotonic() + 120, 0
        while self.old_preferences().get("scheme") != "wubi":
            if time.monotonic() > deadline:
                raise RuntimeError(f"wubi not selected; on screen: {self.on_screen()[:40]}")
            shown = self.on_screen()
            steps += 1
            if steps <= 4:
                self.shot(f"old-wubi-step-{steps}")
                self.dump(f"old-wubi-step-{steps}")
            if "五笔 86" in shown:
                self.tap_any("五笔 86")
            elif any(label.startswith("下载五笔码表") for label in shown):
                raise RuntimeError(f"the old app does not accept the placed pack: {shown[:40]}")
            else:
                self.press("五笔")
            time.sleep(3)
        self.shot("old-scheme-chosen")
        return self.old_preferences().get("scheme")

    def wubi_frequency(self):
        """反复选第二候选，直到它排到首位。"""
        for keys in ("wq", "wg", "kh", "tg"):
            self.compose(keys)
            found = self.candidates()
            if len(found) < 2:
                continue
            word, seen = found[1][0], [[c[0] for c in found][:5]]
            for _ in range(5):
                bounds = next((b for label, b in self.candidates() if label == word), None)
                if not bounds:
                    break
                self.tap_bounds(bounds)
                self.committed(word)
                self.compose(keys)
                seen.append(self.words()[:5])
                if self.words()[:1] == [word]:
                    rows = self.old_rows("wubi")
                    if not any(row[1] == word for row in rows):
                        raise RuntimeError(f"first on screen but no wubi row for {word}: {rows[:10]}")
                    self.made["wubi"] = [keys, word]
                    return {"keys": keys, "word": word, "seen": seen, "rows": rows[:10]}
        raise RuntimeError("no code whose second candidate could be moved to the top")

    def english_mode(self):
        self.open_page()
        time.sleep(2)
        pressed = self.tap_any("中", "中/英", "中英", "中/En", contains=False)
        self.open_page()
        time.sleep(2)
        self.tap_any("a", "A")
        time.sleep(2)
        state = self.text()
        if not (state["text"] or "").lower().startswith("a"):
            raise RuntimeError(f"after {pressed!r} the field reads {state}; keys {self.on_screen()[:60]}")
        return {"pressed": pressed, "field": state}

    def latin_row(self, keys):
        self.open_page()
        table = self.key_table(sorted(set(keys)))
        for key in keys:
            self.tap_bounds(table[key])
        time.sleep(3)
        self.top_of_keys = min(table[key][1] for key in keys)
        found = [(b[0], label, b) for label, b in self.labels() if b[3] <= self.top_of_keys and LATIN.match(label)]
        return [(label, b) for _, label, b in sorted(found)]

    def english_frequency(self):
        """中文全拼下打混出英文候选的串，点一个英文候选。出厂设置下键满五个字母才出补全，不足时只有原样的词。"""
        seen = {}
        for keys in ("keybo", "compu", "beaut", "app"):
            found = self.latin_row(keys)
            self.shot(f"old-english-{keys}")
            self.dump(f"old-english-{keys}")
            seen[keys] = [label for label, _ in found]
            wanted = [(label, b) for label, b in found if label.lower().startswith(keys)
                      and (len(label) > len(keys) or keys == "app")]
            if not wanted:
                continue
            word, bounds = wanted[0]
            self.tap_bounds(bounds)
            time.sleep(8)
            rows = self.old_rows("english")
            if not any(word.lower() in (str(row[0]).lower(), str(row[1]).lower()) for row in rows):
                raise RuntimeError(f"no english row after picking {word!r}: {rows[:10]}")
            self.made["english-frequency"] = word.lower()
            return {"keys": keys, "candidates": seen[keys][:8], "picked": word, "rows": rows[:10]}
        raise RuntimeError(f"no english candidate: {seen}; on screen {self.on_screen()[:50]}")

    def clip_pin(self):
        self.open_page()
        time.sleep(2)
        self.tap_any("剪贴板", contains=True)
        self.shot("old-clip-panel")
        self.dump("old-clip-panel")
        _, (x0, y0, x1, y1) = next((c for c in self.labels() if CLIPS[0] in c[0]), (None, (0, 0, 0, 0)))
        if x1 == 0:
            raise RuntimeError(f"{CLIPS[0]} is not on the clipboard panel: {self.on_screen()[:50]}")
        if not any(label == "固定" for label in self.on_screen()):
            x, y = (x0 + x1) // 2, (y0 + y1) // 2
            self.sh(f"input swipe {x} {y} {x} {y} 1000")
            time.sleep(1.5)
        self.shot("old-clip-actions")
        self.dump("old-clip-actions")
        self.tap_any("固定")
        history = json.loads(self.read("files/MSIME/clipboard_history.json"))
        pinned = [e["text"] for e in history if isinstance(e, dict) and e.get("pinned")]
        if not pinned:
            raise RuntimeError(f"nothing pinned: {history}")
        self.made["pinned"] = pinned[0]
        return {"pinned": pinned}

    def stored_items(self, raw):
        """最近项偏好里存着的字串。补充平面字符的实体写法先还原。"""
        raw = re.sub(r"&#(\d+);", lambda found: chr(int(found.group(1))), raw or "")
        raw = raw.encode("utf-16", "surrogatepass").decode("utf-16", "replace")
        # 本应用用单元分隔符连接各项，XML 解析器不收这个字符
        raw = raw.replace("\x1f", " ")
        found = []
        if raw.strip():
            for node in ET.fromstring(raw.encode("utf-8")):
                if node.tag == "set":
                    found += [item.text for item in node]
                elif node.tag == "string" and (node.text or "").startswith("["):
                    found += json.loads(node.text)
                elif node.tag == "string":
                    found += (node.text or "").split()
        return found

    def recent(self, kind, button, category):
        self.open_page()
        time.sleep(2)
        # “最近复制”条盖着工具栏
        if "最近复制" in self.on_screen():
            self.tap_any("×")
        self.tap_any(button)
        time.sleep(2)
        # 面板开在“最近”页上，是空的，先换到有内容的分类
        prefix = "表情分类" if kind == "emoji" else "符号分类"
        tab = next((node for node in self.tree().iter("node") if node.get("package") == self.app
                    and (node.get("content-desc") or "").startswith(prefix)
                    and category in node.get("content-desc") + (node.get("text") or "")), None)
        if tab is None:
            raise RuntimeError(f"no {category} category on the {kind} panel: {self.on_screen()[:60]}")
        self.tap_bounds(driver._bounds(tab))
        time.sleep(2)
        self.shot(f"old-{kind}-panel")
        tree = self.tree()
        self.dump(f"old-{kind}-panel", tree)
        grid = next((node for node in tree.iter("node") if "网格" in (node.get("content-desc") or "")), None)
        if grid is None:
            raise RuntimeError(f"no grid on the {kind} panel: {self.on_screen()[:60]}")
        cells = [node for node in grid.iter("node") if node is not grid and node.get("text")][:4]
        tried = []
        for node in cells:
            value = node.get("text")
            self.tap_bounds(driver._bounds(node))
            time.sleep(3)
            tried.append(value)
            stored = self.stored_items(self.read(f"shared_prefs/android-{kind}-recents.xml"))
            if value in stored:
                self.made[f"recent-{kind}"] = value
                return {"picked": value, "stored": stored[:10]}
        raise RuntimeError(f"nothing recorded in android-{kind}-recents after {tried}: {self.on_screen()[:60]}")

    def app_mode(self):
        facts = self.english_mode()
        time.sleep(5)
        stored = self.old_shared("android-input-modes")
        self.require(PAGE_PACKAGE in stored, f"the old app has not recorded the mode: {stored!r}")
        self.made["app-mode"] = PAGE_PACKAGE
        return facts

    def helpcode_default(self):
        """旧版全拼辅助码默认开，本应用默认关。用户没动过时要带过来的是“开”；点关了反而和本应用默认值分不开。"""
        value = self.old_preferences().get("quanpin_helpcode", {}).get("enabled", True)
        self.require(value is True, f"the old app does not have it on by default: {value!r}")
        self.made["helpcode"] = value
        return value

    def keyboard_skin(self):
        self.home("首页", "皮肤")
        self.press("纸白")
        time.sleep(3)
        self.shot("old-skin-chosen")
        skin = self.old_preferences().get("android_keyboard_skin_light")
        self.require(str(skin).startswith("theme:"), f"skin is {skin!r}; on screen: {self.on_screen()[:40]}")
        self.made["skin"] = skin
        return skin

    def statistics(self):
        # 旧版默认不记，先在统计页打开；从没开过时页面中间有“开启”，否则在右上角菜单里
        self.home("统计")
        if "开启" in self.on_screen():
            self.tap_any("开启")
        else:
            self.tap_any("统计选项")
            self.tap_any("记录打字统计")
        self.require(not any("记录已关闭" in label for label in self.on_screen()),
                     f"statistics still off: {self.on_screen()[:30]}")
        self.shot("old-statistics-on")
        for keys in ("shijie", "nihao"):
            self.compose(keys)
            label, bounds = self.candidates()[0]
            self.tap_bounds(bounds)
            self.committed(label)
        time.sleep(35)
        self.home("首页")
        total = json.loads(self.read(f"{STATE}/typing-statistics.json") or "{}").get("total")
        if not total:
            raise RuntimeError(f"the old app recorded no typing statistics: {total!r}")
        self.made["statistics"] = total
        return total

    # 新版

    def new_read(self, path):
        return self.sh(f"cat /data/data/{NEW_APP}/{path} 2>/dev/null")

    def require(self, condition, detail):
        if not condition:
            raise RuntimeError(detail)
        return str(detail)[:600]

    def new_statistics(self):
        folder = Path(tempfile.mkdtemp())
        for suffix in ("", "-wal"):
            self.device.adb("pull", f"/data/data/{NEW_APP}/databases/statistics.db{suffix}",
                            str(folder / f"statistics.db{suffix}"), check=False)
        database = sqlite3.connect(folder / "statistics.db")
        try:
            days = database.execute("select total(chinese + latin + digit + punctuation + other) from day").fetchone()[0]
            carried = database.execute("select total(chars) from carried_over").fetchone()[0]
        finally:
            database.close()
        wanted = self.made["statistics"]
        return self.require(days + carried == wanted, f"old total {wanted}, new days {days} + carried {carried}")

    def clips_stored(self):
        lines = []
        for node in ET.fromstring(self.new_read("shared_prefs/msime_clipboard.xml")):
            lines += [base64.b64decode(x).decode("utf-8", errors="replace") for x in (node.text or "").split()]
        return lines

    def check(self, key, name, action):
        """旧版里没造出来的项记成一步“未验”，不当通过。别的台负责的项这里不提。"""
        if key not in OWNED[self.args.batch]:
            return
        if key not in self.made:
            def missing():
                raise RuntimeError(f"unverified: {key} was not created in the old app")
            self.step(f"unverified-{name}", missing)
            return
        self.step(f"new-{name}", action)

    def verify_batch(self):
        session = NewSession(self, NEW_APP)
        self.step("new-keyboard-shows", lambda: self.first_show(session))
        time.sleep(45)
        self.shot("new-keyboard")
        # 统计先核：后面在新版里打字会往上加
        self.check("statistics", "statistics", self.new_statistics)
        self.check("wubi", "wubi-scheme", lambda: self.expect_setting("chinese_scheme", "2"))
        self.check("wubi", "wubi-typed", lambda: self.expect_typed(session, *self.made["wubi"]))
        self.check("english-frequency", "english-frequency", lambda: self.require(
            self.made["english-frequency"] in self.new_read("files/userdata/journal.tsv").lower(),
            f"{self.made['english-frequency']} in journal.tsv: "
            + self.new_read("files/userdata/journal.tsv")[-600:]))
        self.check("pinned", "pinned-clip", lambda: self.require(
            any(x.startswith("P\t") and self.made["pinned"] in x for x in self.clips_stored()), self.clips_stored()))
        for kind in ("emoji", "symbol"):
            key = f"recent-{kind}"
            self.check(key, key, lambda: self.require(
                self.made[key] in self.stored_items(self.new_read("shared_prefs/msime_recent.xml")),
                self.new_read("shared_prefs/msime_recent.xml")))
        self.check("app-mode", "app-mode-file", lambda: self.require(
            PAGE_PACKAGE in self.new_read("no_backup/app-modes"), self.new_read("no_backup/app-modes")))

        def english_in_page():
            session.use_layout("qwerty")
            session.open("text")
            session.type_keys(["a", "b"])
            time.sleep(2)
            # 英文补全会让字母停在组字区；按空格看落下的字，停在中文时这里是汉字
            session.tap_key("space")
            time.sleep(2)
            state = self.state()
            text = state["text"]
            return self.require(text.isascii() and text.lower().startswith("ab") and state["composingStart"] < 0, state)
        self.check("app-mode", "app-mode-typed", english_in_page)
        # 本应用不带过旧皮肤，只在升级记录里列出来告诉用户
        def skin_listed():
            stored = self.new_read("shared_prefs/msime_upgrade.xml")
            names = [n.text for group in ET.fromstring(stored) if group.get("name") == "unsupported" for n in group]
            self.require("theme" in names, f"unsupported list: {names}")
            # 升级页一打开首页的提示卡就收掉，先截首页
            self.home()
            self.shot("new-home-notice")
            self.dump("new-home-notice")
            self.sh(f"am start -W -f 0x10008000 -n {NEW_APP}/{NAMESPACE}.ime.ReleasedDataActivity")
            time.sleep(3)
            self.seek("自定义主题与皮肤没有接过来", contains=True)
            self.shot("new-upgrade-page")
            self.dump("new-upgrade-page")
            return f"listed and shown: {names}"
        self.check("skin", "skin-listed", skin_listed)
        self.check("helpcode", "helpcode", lambda: self.expect_setting("helpcode.quanpin_helpcode", "true"))
        self.shot("new-after-checks")
        after = self.snapshot("after")
        gone = sorted(p for p in self.before if p not in after)
        self.note("old_files", {"before": len(self.before), "gone": gone[:80]})

    # 流程

    def make_batch(self):
        group = self.args.batch
        if group == "wubi":
            if (self.step("old-wubi-pack", self.place_wubi_pack)
                    and self.step("old-wubi-scheme", self.wubi_scheme)):
                self.step("old-wubi-frequency", self.wubi_frequency)
        elif group == "latin":
            self.step("old-english-frequency", self.english_frequency)
        elif group == "habits":
            clipboard = lambda: self.toggle("clipboard", "我的", "隐私", "本机", "剪贴板历史", authenticate=True)
            if self.step("old-clipboard-on", clipboard):
                self.step("old-clips", lambda: self.twice(self.copy_clips))
                self.step("old-clip-pin", self.clip_pin)
            self.step("old-recent-emoji", lambda: self.recent("emoji", "☺", "😀"))
            self.step("old-recent-symbol", lambda: self.recent("symbol", "符", "中文"))
            # 切成英文会留在这个应用上，放最后
            self.step("old-app-mode", self.app_mode)
        else:
            self.step("old-statistics", self.statistics)
            self.step("old-helpcode", self.helpcode_default)
            self.step("old-skin", self.keyboard_skin)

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
        self.make_batch()
        self.note("owned", list(OWNED[self.args.batch]))
        self.note("made", self.made)
        self.logs("old")
        self.sh(f"ime enable {self.old_ime}; ime set {self.old_ime}")
        if self.step("upgrade", self.upgrade):
            self.step("verify", self.verify_batch)
        self.logs("upgrade")
