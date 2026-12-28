"""升级第一批：probe.py 没覆盖到的几类，一组一台。旧版里只用界面和按键造，造不出来就如实记未验，不手写旧格式文件。

组：wubi 五笔调频；latin 英文用户词与调频；habits 剪贴板置顶、最近使用、按应用记忆；settings 辅助码、主题、打字统计。
旧版界面的文字有些是按说明猜的，找不到时那一步会失败并存下截图和界面树。
"""
import base64
import json
import re
import sqlite3
import tempfile
import time
import xml.etree.ElementTree as ET
from pathlib import Path

from probe import CLIPS, NEW_APP, PAGE_PACKAGE, STATE, NewSession, Probe

LATIN = re.compile(r"^[A-Za-z]+$")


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
        database = sqlite3.connect(folder / "msime_user.db")
        try:
            return database.execute("select key, value, operation, user_inserted from user_dictionary_operations "
                                    "where dictionary = ?", (dictionary,)).fetchall()
        finally:
            database.close()

    def old_preferences(self):
        return json.loads(self.read(f"{STATE}/preferences.json"))

    def wubi_scheme(self):
        self.home("首页", "输入")
        self.press("语言与方案")
        self.shot("old-scheme-page")
        self.dump("old-scheme-page")
        self.press("添加方案")
        self.shot("old-scheme-add")
        self.dump("old-scheme-add")
        self.press("五笔", contains=True)
        time.sleep(3)
        if self.old_preferences().get("scheme") != "wubi":
            self.press("五笔", contains=True)
            time.sleep(3)
        scheme = self.old_preferences().get("scheme")
        self.shot("old-scheme-chosen")
        if scheme != "wubi":
            raise RuntimeError(f"scheme is {scheme!r}; on screen: {self.on_screen()[:40]}")
        return scheme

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
        time.sleep(2)
        self.top_of_keys = min(table[key][1] for key in keys)
        found = [(b[0], label, b) for label, b in self.labels() if b[3] <= self.top_of_keys and LATIN.match(label)]
        return [(label, b) for _, label, b in sorted(found)]

    def english_word(self):
        word = "zzqv"
        self.latin_row(word)
        pressed = None
        for label in ("换行", "回车", "完成", "发送", "确定", "Enter", "↵", "⏎"):
            if any(text == label for text, _ in self.labels()):
                pressed = self.tap_any(label)
                break
        if not pressed:
            self.shot("old-english-enter")
            self.sh("input keyevent KEYCODE_ENTER")
        time.sleep(5)
        rows = self.old_rows("english")
        if not any(word in row[0] for row in rows):
            raise RuntimeError(f"the old app recorded no english row for {word} (enter via {pressed}): {rows[:10]}")
        self.made["english-word"] = word
        return {"rows": rows[:10], "enter": pressed, "field": self.text()}

    def english_frequency(self):
        found = self.latin_row("th")
        shown = [label for label, _ in found]
        if len(found) < 3:
            raise RuntimeError(f"not enough english candidates: {shown}; on screen {self.on_screen()[:50]}")
        word = found[2][0]
        self.tap_bounds(found[2][1])
        time.sleep(5)
        rows = self.old_rows("english")
        if not any(row[0] == word.lower() for row in rows):
            raise RuntimeError(f"no english row after picking {word!r}: {rows[:10]}")
        self.made["english-frequency"] = word.lower()
        return {"candidates": shown[:8], "picked": word, "rows": rows[:10]}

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

    def recent(self, kind, *buttons):
        self.open_page()
        time.sleep(2)
        self.tap_any(*buttons, contains=True)
        time.sleep(2)
        self.shot(f"old-{kind}-panel")
        self.dump(f"old-{kind}-panel")
        picks = [(label, b) for label, b in self.labels()
                 if len(label) <= 4 and all(ord(c) >= 0x2190 and not 0x3400 <= ord(c) <= 0x9fff for c in label)]
        for label, bounds in picks[:4]:
            self.tap_bounds(bounds)
            time.sleep(2)
            text = self.text()["text"]
            if text and label in text:
                self.made[f"recent-{kind}"] = label
                return {"picked": label, "field": text}
        raise RuntimeError(f"nothing from the {kind} panel reached the field: {self.on_screen()[:60]}")

    def app_mode(self):
        facts = self.english_mode()
        time.sleep(5)
        self.made["app-mode"] = PAGE_PACKAGE
        return facts

    def helpcode_default(self):
        """旧版全拼辅助码默认开，本应用默认关。用户没动过时要带过来的是“开”；点关了反而和本应用默认值分不开。"""
        value = self.old_preferences().get("quanpin_helpcode", {}).get("enabled", True)
        self.require(value is True, f"the old app does not have it on by default: {value!r}")
        self.made["helpcode"] = value
        return value

    def dark_theme(self):
        for path in (("首页", "皮肤"), ("首页", "键盘", "皮肤")):
            try:
                self.home(*path)
                break
            except RuntimeError as error:
                print(f"path {path}: {error}", flush=True)
        self.shot("old-skin-page")
        self.dump("old-skin-page")
        self.press("深色", contains=True)
        time.sleep(3)
        theme = self.old_preferences().get("theme")
        if theme != "dark":
            raise RuntimeError(f"theme is {theme!r}; on screen: {self.on_screen()[:40]}")
        self.made["theme"] = theme
        return theme

    def statistics(self):
        for keys in ("shijie", "nihao"):
            self.compose(keys)
            label, bounds = self.candidates()[0]
            self.tap_bounds(bounds)
            self.committed(label)
        time.sleep(20)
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
        """旧版里没造出来的项记成一步“未验”，不当通过。"""
        if key not in self.made:
            self.note(f"unverified-{key}", "not created in the old app")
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
        for key in ("english-word", "english-frequency"):
            self.check(key, key, lambda: self.require(
                self.made[key] in self.new_read("files/userdata/journal.tsv").lower(),
                f"{self.made[key]} in journal.tsv: " + self.new_read("files/userdata/journal.tsv")[-600:]))
        self.check("pinned", "pinned-clip", lambda: self.require(
            any(x.startswith("P\t") and self.made["pinned"] in x for x in self.clips_stored()), self.clips_stored()))
        for kind in ("emoji", "symbol"):
            key = f"recent-{kind}"
            self.check(key, key, lambda: self.require(
                self.made[key] in self.new_read("shared_prefs/msime_recent.xml"),
                self.new_read("shared_prefs/msime_recent.xml")))
        self.check("app-mode", "app-mode-file", lambda: self.require(
            PAGE_PACKAGE in self.new_read("no_backup/app-modes"), self.new_read("no_backup/app-modes")))

        def english_in_page():
            session.use_layout("qwerty")
            session.open("text")
            session.type_keys(["a", "b"])
            time.sleep(2)
            state = self.state()
            return self.require(state["text"].lower() == "ab" and state["composingStart"] < 0, state)
        self.check("app-mode", "app-mode-typed", english_in_page)
        self.check("theme", "theme", lambda: self.expect_setting("appearance.theme_mode", "dark"))
        self.check("helpcode", "helpcode", lambda: self.expect_setting("helpcode.quanpin_helpcode", "true"))
        self.shot("new-after-checks")
        after = self.snapshot("after")
        gone = sorted(p for p in self.before if p not in after)
        self.note("old_files", {"before": len(self.before), "gone": gone[:80]})

    # 流程

    def make_batch(self):
        group = self.args.batch
        if group == "wubi":
            if self.step("old-wubi-scheme", self.wubi_scheme):
                self.step("old-wubi-frequency", self.wubi_frequency)
        elif group == "latin":
            if self.step("old-english-mode", self.english_mode):
                self.step("old-english-word", self.english_word)
                self.step("old-english-frequency", self.english_frequency)
        elif group == "habits":
            clipboard = lambda: self.toggle("clipboard", "我的", "隐私", "本机", "剪贴板历史", authenticate=True)
            if self.step("old-clipboard-on", clipboard):
                self.step("old-clips", lambda: self.twice(self.copy_clips))
                self.step("old-clip-pin", self.clip_pin)
            self.step("old-recent-emoji", lambda: self.recent("emoji", "表情"))
            self.step("old-recent-symbol", lambda: self.recent("symbol", "符号", "?123"))
            # 切成英文会留在这个应用上，放最后
            self.step("old-app-mode", self.app_mode)
        else:
            self.step("old-statistics", self.statistics)
            self.step("old-helpcode", self.helpcode_default)
            self.step("old-theme", self.dark_theme)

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
        self.note("made", self.made)
        self.logs("old")
        self.sh(f"ime enable {self.old_ime}; ime set {self.old_ime}")
        if self.step("upgrade", self.upgrade):
            self.step("verify", self.verify_batch)
        self.logs("upgrade")
