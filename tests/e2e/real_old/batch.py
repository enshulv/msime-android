"""升级验收：probe.py 没覆盖到的几类，一组一台。旧版里先用界面和按键造；界面造不出的，按旧版自己的格式写进去、
重启旧版由它读出来并用到，记进 written，汇总里和界面造的分开标。两样都不成就记未验。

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

from probe import CJK, CLIPS, NAMESPACE, NEW_APP, NOT_CANDIDATES, PAGE_PACKAGE, STATE, NewSession, Probe, driver

LATIN = re.compile(r"^[A-Za-z]+$")
# 每一台只造、只报自己这几项；汇总见 roundup.py
OWNED = {"wubi": ("wubi",), "latin": ("english-frequency", "english-user-word"),
         "habits": ("pinned", "recent-emoji", "recent-symbol", "app-mode"),
         "settings": ("statistics", "helpcode", "skin"),
         "shuangpin": ("custom-shuangpin", "nine-key-custom"),
         "lists": ("phrase-note-category", "clipboard-category"),
         "community": ("community-skin", "symbol-pack", "phrase-pack")}
WRITTEN = "旧版格式写入、旧版读回确认"
# 旧版 0.11.0 固定的五笔码表包
WUBI_URL = "https://github.com/metasequoiaime/msime-dictionary/releases/download/dict-v2.1.2/msime-wubi.db"
WUBI_SHA256 = "2e1ff8eaaa4a6dee7fc0947c17c4bf58f5bf5fc5c8a2f87c2ed7ccbf9926b146"
WUBI_SIZE = 142508032


class Batch(Probe):
    def __init__(self, args):
        super().__init__(args)
        self.written = {}

    def mark_written(self, key, label=WRITTEN):
        self.written[key] = label
        self.note("written", self.written)

    # 改旧版的文件

    def put(self, path, data):
        """用 root 写旧版私有目录里的一个文件，属主和标签改回应用自己的。调用前旧版应已停掉。"""
        local = self.private / "put.bin"
        local.write_bytes(data.encode("utf-8") if isinstance(data, str) else data)
        self.adb("push", str(local), "/data/local/tmp/put.bin", check=True)
        home = f"/data/data/{self.app}"
        uid = self.sh(f"stat -c %u {home}", check=True)
        folder = path.rsplit("/", 1)[0]
        self.sh(f"mkdir -p {home}/{folder} && cp /data/local/tmp/put.bin {home}/{path} && "
                f"chown -R {uid}:{uid} {home}/{folder} && restorecon -R {home}/files && rm /data/local/tmp/put.bin",
                check=True)

    def stop_old(self):
        self.sh(f"am force-stop {self.app}")
        time.sleep(2)

    def start_old(self):
        self.select_ime()
        time.sleep(3)

    def edit_preferences(self, change):
        self.stop_old()
        document = json.loads(self.read(f"{STATE}/preferences.json"))
        # 版本号不变的话旧版当作已经应用过
        document["revision"] = document.get("revision", 0) + 1
        change(document["preferences"])
        self.put(f"{STATE}/preferences.json", json.dumps(document, ensure_ascii=False))

    def pull_database(self, path):
        folder = Path(tempfile.mkdtemp())
        local = folder / Path(path).name
        for suffix in ("", "-wal"):
            self.device.adb("pull", f"/data/data/{self.app}/{path}{suffix}", str(local) + suffix, check=False)
        if not local.exists():
            raise RuntimeError(f"the old app has not created {path}")
        return local

    def edit_database(self, path, statements):
        """旧版停着时改它的一个库：拉下来执行，合并 WAL，放回去。"""
        local = self.pull_database(path)
        database = sqlite3.connect(local)
        try:
            with database:
                for statement, values in statements:
                    changed = database.execute(statement, values).rowcount
                    if changed < 1:
                        raise RuntimeError(f"nothing changed: {statement} {values}")
            database.execute("pragma wal_checkpoint(truncate)")
        finally:
            database.close()
        home = f"/data/data/{self.app}"
        self.sh(f"rm -f {home}/{path}-wal {home}/{path}-shm", check=True)
        self.put(path, local.read_bytes())

    def generation_file(self, name):
        """工作词库那一代里的某个库，相对应用私有目录。"""
        home = f"/data/data/{self.app}"
        found = self.sh(f"cd {home} && ls {STATE}/user/dictionaries/*/{name}").split()
        configured = self.read("files/runtime-options.json")
        current = [path for path in found if path.split("/")[-2] in configured]
        if not current and len(found) != 1:
            raise RuntimeError(f"cannot tell which generation is in use: {found}")
        return (current or found)[0]

    def journal_row(self, dictionary, key, value, weight, user_inserted, display=""):
        return ("insert or replace into user_dictionary_operations"
                "(dictionary, key, value, operation, weight, display, user_inserted, updated_at) "
                "values (?, ?, ?, 'upsert', ?, ?, ?, ?)",
                (dictionary, key, value, weight, display, user_inserted, int(time.time())))

    def ensure_journal(self):
        """日志库要到第一次对候选调频时才建，不手建：全拼下点一次第二候选让旧版自己建。"""
        path = f"/data/data/{self.app}/{STATE}/user/msime_user.db"
        if not self.sh(f"ls {path} 2>/dev/null"):
            self.compose("shi")
            found = self.candidates()
            self.require(len(found) > 1, f"no second candidate for shi: {found}")
            self.tap_bounds(found[1][1])
            self.committed(found[1][0])
            time.sleep(8)
        self.require(self.sh(f"ls {path} 2>/dev/null"), "the old app did not create msime_user.db")
        return path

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

    def compose(self, keys):
        """打一串字母，等候选出来。候选条在第一排字母键上面；只按打过的键算上沿时，
        第一排字母会被当成候选。"""
        self.open_page()
        table = self.key_table(sorted(set(keys) | {"q", "p"}))
        for key in keys:
            self.tap_bounds(table[key])
        time.sleep(2)
        self.top_of_keys = min(table["q"][1], table["p"][1])
        deadline = time.monotonic() + 30
        while not self.row() and time.monotonic() < deadline:
            time.sleep(2)

    def step(self, name, action):
        ok = super().step(name, action)
        # 旧版里造数据的步骤失败时，把当时旧版有哪些文件、日志和偏好一起带出来
        if not ok and name.startswith("old-"):
            home = f"/data/data/{self.app}"
            for suffix, command in (("files", f"cd {home} && find . -type f ! -path './cache/*' -exec ls -l {{}} +"),
                                    ("logcat", "logcat -d -b all -t 4000"),
                                    ("preferences", f"cat {home}/{STATE}/preferences.json")):
                try:
                    (self.out / f"failed-{name}.{suffix}.txt").write_text(self.sh(command), encoding="utf-8")
                except Exception as error:
                    print(f"no {suffix} for {name}: {error!r}", flush=True)
        return ok

    def row(self):
        """按键上方最靠下那一排的汉字与英文候选，从左到右；标签末尾的星号记号去掉。"""
        found = []
        for label, b in self.labels():
            # 五笔候选的标签第二行是编码提示
            word = label.split("\n")[0].rstrip("*")
            if b[3] <= self.top_of_keys and (CJK.match(word) or LATIN.match(word)) and word not in NOT_CANDIDATES:
                found.append((b[1], b[0], word, b))
        bottom = max((c[0] for c in found), default=0)
        return [(word, b) for top, _, word, b in sorted(found, key=lambda c: c[1]) if abs(top - bottom) < 40]

    def candidates(self):
        return [(word, b) for word, b in self.row() if CJK.match(word)]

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
        """挑同一个编码下有两个词的码，点第二个；界面上没排到首位就按旧版格式改两个库。"""
        lexicon = self.generation_file("msime-pinyin.db")
        database = sqlite3.connect(self.pull_database(lexicon))
        try:
            rows = database.execute("select key, value, weight from wubi86 where length(key) between 2 and 3 "
                                    "order by length(key), key, weight desc").fetchall()
        finally:
            database.close()
        grouped = {}
        for key, value, weight in rows:
            if "z" not in key and CJK.match(value):
                grouped.setdefault(key, []).append((value, weight))
        codes, letters = [], set()
        for key, words in grouped.items():
            if len(words) > 1 and words[0][0] != words[1][0] and key[0] not in letters:
                codes.append((key, words))
                letters.add(key[0])
            if len(codes) == 4:
                break
        self.require(codes, f"no code with two words among {len(rows)} rows")
        seen = {}
        for keys, words in codes:
            target = words[1][0]
            self.compose(keys)
            seen[keys] = self.words()[:5]
            bounds = next((b for label, b in self.candidates() if label == target), None)
            if not bounds or seen[keys][:1] == [target]:
                continue
            self.tap_bounds(bounds)
            self.committed(target)
            time.sleep(8)
            self.compose(keys)
            self.shot(f"old-wubi-after-{keys}")
            if self.words()[:1] == [target]:
                self.require(any(row[1] == target for row in self.old_rows("wubi")), f"no wubi row for {target}")
                self.made["wubi"] = [keys, target]
                return {"keys": keys, "word": target, "before": seen[keys], "made": "by tapping"}
        keys, words = codes[0]
        target, weight = words[1][0], min(words[0][1] + 1000, 100000000)
        self.stop_old()
        self.edit_database(lexicon, [("update wubi86 set weight = ? where key = ? and value = ?",
                                      (weight, keys, target))])
        self.edit_database(f"{STATE}/user/msime_user.db", [self.journal_row("wubi", keys, target, weight, 0)])
        self.start_old()
        self.compose(keys)
        self.shot(f"old-wubi-written-{keys}")
        after = self.words()[:5]
        self.require(after[:1] == [target], f"the old app still shows {after} for {keys}, wrote {target}")
        self.mark_written("wubi")
        self.made["wubi"] = [keys, target]
        return {"keys": keys, "word": target, "after": after, "tapped": seen}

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

    def latin_words(self, keys):
        self.compose(keys)
        return [(word, b) for word, b in self.row() if LATIN.match(word)]

    def english_frequency(self):
        """先试界面：本身是英文词、切不成完整拼音的串，点那个不在首位的英文候选。
        不成就改英文词表的权重：出厂设置下五个字母起首屏只出一个补全，权重换了首屏出的词跟着换。"""
        self.ensure_journal()
        seen = {}
        for word in ("app", "dog", "cat"):
            self.compose(word)
            row = self.row()
            seen[word] = [label for label, _ in row][:8]
            index = next((n for n, (label, _) in enumerate(row) if label.lower() == word), 0)
            if index < 1:
                continue
            self.shot(f"old-english-{word}")
            self.tap_bounds(row[index][1])
            time.sleep(8)
            if any(str(found[0]).lower() == word for found in self.old_rows("english")):
                self.made["english-frequency"] = word
                return {"picked": word, "candidates": seen[word], "made": "by tapping"}
        lexicon = self.generation_file("msime-english.db")
        database = sqlite3.connect(self.pull_database(lexicon))
        try:
            top = database.execute("select max(weight) from english_words").fetchone()[0]
            words = database.execute("select word, display from english_words where word like 'compu%' "
                                     "and length(word) > 5 order by weight desc limit 8").fetchall()
        finally:
            database.close()
        before = [label for label, _ in self.latin_words("compu")]
        shown = [label.lower() for label in before]
        word, display = next((w, d) for w, d in words if w not in shown)
        self.stop_old()
        self.edit_database(lexicon, [("update english_words set weight = ? where word = ?", (top + 1000, word))])
        self.edit_database(f"{STATE}/user/msime_user.db",
                           [self.journal_row("english", word, display, top + 1000, 0, display)])
        self.start_old()
        after = [label for label, _ in self.latin_words("compu")]
        self.shot("old-english-written")
        self.require(word in [label.lower() for label in after], f"{word} not shown: {before} then {after}")
        self.mark_written("english-frequency")
        self.made["english-frequency"] = word
        return {"before": before, "after": after, "tapped": seen}

    def english_user_word(self):
        """旧版界面造不出自造英文词：在词表和日志库里各写一行。"""
        self.ensure_journal()
        word = "qevlar"
        lexicon = self.generation_file("msime-english.db")
        database = sqlite3.connect(self.pull_database(lexicon))
        try:
            top = database.execute("select max(weight) from english_words").fetchone()[0]
        finally:
            database.close()
        self.stop_old()
        self.edit_database(lexicon, [("insert into english_words(word, display, weight) values (?, ?, ?)",
                                      (word, word, top + 1000))])
        self.edit_database(f"{STATE}/user/msime_user.db",
                           [self.journal_row("english", word, word, top + 1000, 1, word)])
        self.start_old()
        after = [label for label, _ in self.latin_words("qevla")]
        self.shot("old-english-user-word")
        self.require(word in [label.lower() for label in after], f"the old app does not offer {word}: {after}")
        self.mark_written("english-user-word")
        self.made["english-user-word"] = word
        return after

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
        self.compose("nihao")
        found = self.candidates()
        if found:
            self.tap_bounds(found[0][1])
            self.committed(found[0][0])
        time.sleep(35)
        total = json.loads(self.read(f"{STATE}/typing-statistics.json") or "{}").get("total")
        written = not total
        if written:
            total = 4321
            today = self.sh("date +%Y-%m-%d")
            self.stop_old()
            self.put(f"{STATE}/typing-statistics.json",
                     json.dumps({"enabled": True, "total": total, "days": {today: 321}}))
            self.start_old()
        self.home("统计")
        self.shot("old-statistics-page")
        shown = [label.replace(",", "") for label in self.on_screen()]
        if written:
            self.require(any(str(total) in label for label in shown), f"{total} is not on the page: {shown[:40]}")
            self.mark_written("statistics")
        self.made["statistics"] = total
        return {"total": total, "page": shown[:30]}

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

    def in_journal(self, wanted):
        journal = self.new_read("files/userdata/journal.tsv")
        return self.require(wanted in journal, f"no {wanted!r} in journal.tsv: {journal[-600:]!r}") and wanted

    def unsupported(self):
        stored = self.new_read("shared_prefs/msime_upgrade.xml")
        return [n.text for group in ET.fromstring(stored) if group.get("name") == "unsupported" for n in group]

    def listed_to_user(self, item, sentence):
        """没接过来的项：升级记录里有，升级页上写得出来。"""
        names = self.unsupported()
        self.require(any(name == item or (item.endswith(":") and name.startswith(item)) for name in names),
                     f"{item} not in the unsupported list: {names}")
        # 升级页一打开首页的提示卡就收掉，先截首页
        self.home()
        self.shot("new-home-notice")
        self.sh(f"am start -W -f 0x10008000 -n {NEW_APP}/{NAMESPACE}.ime.ReleasedDataActivity")
        time.sleep(3)
        self.seek(sentence, contains=True, scrolls=12)
        tag = item.strip(":")
        self.shot(f"new-upgrade-page-{tag}")
        self.dump(f"new-upgrade-page-{tag}")
        return f"listed and shown: {names}"

    def skin_brought(self, wanted):
        """选中的皮肤带过来了：浅色槽位是它，升级记录里不说没接过来。wanted 以冒号结尾时只核种类。"""
        stored = ET.fromstring(self.new_read("shared_prefs/msime_settings.xml"))
        chosen = next((n.text for n in stored if n.get("name") == "android.keyboard_skin_light"), None)
        self.require(chosen and (chosen == wanted or (wanted.endswith(":") and chosen.startswith(wanted))),
                     f"the light slot holds {chosen!r}, wanted {wanted!r}")
        left = [name for name in self.unsupported() if name.startswith("skins")]
        self.require(not left, f"listed as not brought over: {left}")
        return chosen

    def more_checks(self, session):
        pass

    def check_kept(self, after):
        pass

    def verify_batch(self):
        session = NewSession(self, NEW_APP)
        self.step("new-keyboard-shows", lambda: self.first_show(session))
        time.sleep(45)
        self.shot("new-keyboard")
        # 统计先核：后面在新版里打字会往上加
        self.check("statistics", "statistics", self.new_statistics)
        self.check("wubi", "wubi-scheme", lambda: self.expect_setting("chinese_scheme", "2"))
        self.check("wubi", "wubi-typed", lambda: self.expect_typed(session, *self.made["wubi"]))
        # 调出来的英文次序本应用不接，只在升级记录里列数目；自造的英文词要进日志
        self.check("english-frequency", "english-frequency-listed",
                   lambda: self.listed_to_user("english:", "个英文词的顺序没有接过来"))
        self.check("english-user-word", "english-user-word", lambda: self.in_journal(
            f"entry\tenglish\t{self.made['english-user-word']}\t"))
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
        self.check("skin", "skin-brought", lambda: self.skin_brought(self.made["skin"]))
        self.check("helpcode", "helpcode", lambda: self.expect_setting("helpcode.quanpin_helpcode", "true"))
        self.more_checks(session)
        self.shot("new-after-checks")
        after = self.snapshot("after")
        self.check_kept(after)
        gone = sorted(p for p in self.before if p not in after)
        self.note("old_files", {"before": len(self.before), "gone": gone[:80]})

    # 流程

    def make_batch(self):
        group = self.args.batch
        if group == "wubi":
            if (self.step("old-journal", self.ensure_journal)
                    and self.step("old-wubi-pack", self.place_wubi_pack)
                    and self.step("old-wubi-scheme", self.wubi_scheme)):
                self.step("old-wubi-frequency", self.wubi_frequency)
        elif group == "latin":
            self.step("old-english-frequency", self.english_frequency)
            self.step("old-english-user-word", self.english_user_word)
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
