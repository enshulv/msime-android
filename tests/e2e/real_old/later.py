"""升级第二、三批：自定义双拼、常用语备注与分类、剪贴板分类、社区皮肤与插件包。一组一台，见 batch.py。"""
import json
import struct
import time
import uuid

from batch import Batch
from probe import CLIPS, STATE, driver

# 小鹤的表，zh 与 ch 对调：同样按 vh，内置出 zhang，这张表出 chang
CUSTOM_LAYOUT = {
    "initials": {"zh": "i", "ch": "v", "sh": "u"},
    "finals": dict(zip(
        "a o e i u v ai ei ui ao ou iu ie ue ve an en in un ang eng ing ong ia iao ian iang iong ua uo uai uan uang".split(),
        "a o e i u v d w v c z q p t t j f b y h g k s x n m l s x o k r l".split())),
    "zero_initials": {"a": "aa", "ai": "ai", "an": "an", "ang": "ah", "ao": "ao", "e": "ee", "ei": "ei", "en": "en",
                      "eng": "eg", "er": "er", "o": "oo", "ou": "ou"}}
T9 = {letter: str(digit) for digit, letters in enumerate("abc def ghi jkl mno pqrs tuv wxyz".split(), 2)
      for letter in letters}
NINE_LAYOUT = {
    "initials": {name: T9[name[0]] for name in "b p m f d t n l g k h j q x zh ch sh r z c s y w".split()},
    "finals": {name: T9.get(code, "7") for name, code in CUSTOM_LAYOUT["finals"].items()},
    "zero_initials": {name: T9[code[0]] + T9[code[1]] for name, code in CUSTOM_LAYOUT["zero_initials"].items()}}
CHANG = set("长常场唱厂昌尝肠偿畅敞倡")
CATEGORY = str(uuid.UUID(int=0x1111))
PHRASE_CATEGORY = str(uuid.UUID(int=0x2222))
SKIN = {"background": 0x2F4A3A, "keyBackground": 0x9CC4A8, "keyForeground": 0x14283C, "accent": 0xC2410C,
        "actionBackground": 0x1D4ED8, "cornerRadius": 8, "borderWidth": 0, "shadow": 0, "pattern": 0,
        "monospaced": False, "keyShape": "rounded", "keyMaterial": "flat", "keyOpacity": 1, "patternOpacity": 0.15,
        "gradientHorizontal": False, "photoShade": 0.25, "photoPosition": 0.5, "soundPack": "default",
        "pressAnimation": "none"}
SKIN_FILE = f"{STATE}/CustomSkins/library.json"
SYMBOL_PACK = f"{STATE}/plugins/symbol_set/e2e-symbols/plugin.toml"
PHRASE_PACK = f"{STATE}/plugins/phrase_table/e2e-phrases/plugin.toml"
PHRASE_CODE, PHRASE_TEXT = "qzv", "插件短语样本"


def manifest(kind, identifier, name, body):
    return (f'schema_version = 1\nkind = "{kind}"\nid = "{identifier}"\nname = "{name}"\n'
            f'version = "1.0.0"\nlicense = "MIT"\n\n{body}')


class Later(Batch):
    # 旧版

    def choose_shuangpin(self):
        self.home("首页", "输入")
        self.press("语言与方案")
        deadline = time.monotonic() + 90
        while self.old_preferences().get("scheme") != "shuangpin":
            if time.monotonic() > deadline:
                raise RuntimeError(f"shuangpin not selected; on screen: {self.on_screen()[:40]}")
            shown = self.on_screen()
            self.shot("old-scheme-step")
            self.press(next((label for label in ("小鹤双拼", "小鹤") if label in shown), "双拼"))
            time.sleep(3)
        return self.old_preferences().get("shuangpin_profile")

    def custom_shuangpin(self):
        self.edit_preferences(lambda p: p.update(
            shuangpin_profile="custom", shuangpin_custom_profile=CUSTOM_LAYOUT,
            nine_key_shuangpin_profile="custom", nine_key_shuangpin_custom_profile=NINE_LAYOUT))
        self.start_old()
        # 空格键画着的方案名不进界面树，读得到的是工具栏上的方案按钮；记下来、截图，判定看偏好和候选
        self.open_page()
        time.sleep(5)
        self.shot("old-custom-shuangpin-idle")
        self.dump("old-custom-shuangpin-idle")
        button = [node.get("content-desc") for node in self.tree().iter("node")
                  if (node.get("content-desc") or "").startswith("输入方案")]
        kept = self.old_preferences()
        chosen = [kept.get("scheme"), kept.get("shuangpin_profile")]
        self.require(chosen == ["shuangpin", "custom"], f"the preferences say {chosen}")
        # 进程刚起来时头几下按键、候选条都可能慢，读不到就再打一遍
        seen = []
        for attempt in range(3):
            self.compose("vh")
            deadline = time.monotonic() + 20
            words = self.words()
            while not (words and set(words[0]) & CHANG) and time.monotonic() < deadline:
                time.sleep(2)
                words = self.words()
            self.shot(f"old-custom-shuangpin-{attempt}")
            self.dump(f"old-custom-shuangpin-{attempt}")
            seen.append({"field": self.text()["text"], "candidates": words[:6]})
            if words and set(words[0]) & CHANG:
                break
        else:
            raise RuntimeError(f"vh never gave chang, which the custom table says: {seen}")
        self.mark_written("custom-shuangpin")
        self.made["custom-shuangpin"] = "vh"
        return {"scheme_button": button, "typed": seen}

    def nine_key_table(self):
        """旧版启动、打过字之后这份表还在偏好里。九键界面上没有读回，汇总里单独注明。"""
        kept = self.old_preferences()
        self.require(kept.get("nine_key_shuangpin_custom_profile") == NINE_LAYOUT,
                     f"the old app holds {kept.get('nine_key_shuangpin_custom_profile')}")
        self.mark_written("nine-key-custom", "written; kept by the old app, not read back on its screen")
        self.made["nine-key-custom"] = True
        return kept.get("nine_key_shuangpin_profile")

    def phrase_extras(self):
        self.stop_old()
        document = json.loads(self.read(f"{STATE}/CommonPhrases.json"))
        entry = next(p for p in document["phrases"] if p["text"] == "eecommonphrase")
        entry.update(note="样本备注", category=PHRASE_CATEGORY)
        document.setdefault("categories", []).append({"id": PHRASE_CATEGORY, "name": "样本分类"})
        self.put(f"{STATE}/CommonPhrases.json", json.dumps(document, ensure_ascii=False))
        self.start_old()
        self.home("我的", "常用语")
        self.shot("old-common-page")
        shown = self.on_screen()
        self.require(any("样本分类" in x or "样本备注" in x for x in shown), f"the old page shows {shown[:40]}")
        self.mark_written("phrase-note-category")
        self.made["phrase-note-category"] = True
        return shown[:30]

    def tap_described(self, text):
        """按无障碍说明或文字点旧版键盘上的一个节点；有图标按钮的文字只是一个符号。"""
        for node in self.tree().iter("node"):
            if node.get("package") == self.app and any(text in (node.get(k) or "") for k in ("content-desc", "text")):
                self.tap_bounds(driver._bounds(node))
                time.sleep(2)
                return node.get("content-desc") or node.get("text")
        raise RuntimeError(f"no {text!r} on screen: {self.on_screen()[:50]}")

    def clipboard_category(self):
        self.stop_old()
        history = json.loads(self.read("files/MSIME/clipboard_history.json"))
        entry = next(e for e in history if isinstance(e, dict) and CLIPS[0] in e.get("text", ""))
        entry["categoryId"] = CATEGORY
        self.put("files/MSIME/clipboard_history.json", json.dumps(history, ensure_ascii=False))
        self.put("files/MSIME/clipboard_history.json.categories.json",
                 json.dumps([{"id": CATEGORY, "name": "样本类"}], ensure_ascii=False))
        # 工具栏上的剪贴板按钮默认不摆出来
        document = json.loads(self.read(f"{STATE}/preferences.json"))
        document["revision"] = document.get("revision", 0) + 1
        document["preferences"].setdefault("touch_toolbar", {})["clipboard"] = True
        self.put(f"{STATE}/preferences.json", json.dumps(document, ensure_ascii=False))
        self.start_old()
        self.open_page()
        time.sleep(2)
        if "最近复制" in self.on_screen():
            self.tap_any("×")
        try:
            self.tap_described("剪贴板")
        except RuntimeError:
            # 工具栏上没有时走最左边那个功能面板
            self.tap_described("更多")
            self.shot("old-function-panel")
            self.tap_described("剪贴板")
        self.shot("old-clip-panel")
        self.dump("old-clip-panel")
        # 分类收在“本机”这个下拉里
        self.tap_described("选择本机剪贴板分类")
        self.shot("old-clip-categories")
        self.dump("old-clip-categories")
        chosen = self.tap_described("样本类")
        self.shot("old-clip-in-category")
        self.dump("old-clip-in-category")
        shown = self.on_screen()
        self.require(any(CLIPS[0] in x for x in shown), f"after {chosen!r}: {shown[:40]}")
        self.mark_written("clipboard-category")
        self.made["clipboard-category"] = True
        return shown[:30]

    def pixels_of(self, colour):
        """屏幕下半截里是这个底色的像素占比。"""
        raw = self.device.adb("exec-out", "screencap")
        width, height = struct.unpack("<II", raw[:8])
        lower = raw[len(raw) - width * height * 4:][width * 4 * (height // 2):]
        wanted = colour.to_bytes(3, "big")
        hits = sum(1 for i in range(0, len(lower), 16)
                   if all(abs(lower[i + n] - wanted[n]) <= 3 for n in range(3)))
        return hits / (len(lower) / 16)

    def community_skin(self):
        self.open_page()
        time.sleep(2)
        before = self.pixels_of(SKIN["background"])
        self.edit_preferences(lambda p: p.update(android_keyboard_skin_light="design:e2e-skin",
                                                 android_keyboard_skin_dark="design:e2e-skin"))
        self.put(SKIN_FILE, json.dumps([{"id": "e2e-skin", "name": "样本皮肤", "design": SKIN, "updated_at": 1}],
                                       ensure_ascii=False))
        self.start_old()
        self.open_page()
        time.sleep(3)
        self.shot("old-community-skin")
        after = self.pixels_of(SKIN["background"])
        self.require(before < 0.01 and after > 0.05, f"skin background share {before:.3f} then {after:.3f}")
        self.mark_written("community-skin")
        self.made["community-skin"] = True
        return {"background_share": [round(before, 3), round(after, 3)]}

    def packs(self):
        self.stop_old()
        self.put(SYMBOL_PACK, manifest("symbol_set", "e2e-symbols", "样本符号",
                                       '[[groups]]\ntab = "symbols"\ntitle = "样本组"\nitems = ["⁂", "⁑"]\n'))
        self.put(PHRASE_PACK, manifest("phrase_table", "e2e-phrases", "样本短语",
                                       f'[[phrases]]\nkey = "{PHRASE_CODE}"\ntext = "{PHRASE_TEXT}"\n'))

        def enable(preferences):
            preferences.setdefault("plugins", {})["phrase_tables"] = ["e2e-phrases"]
            preferences.setdefault("mixed_input", {})["quick_phrase"] = True
        self.edit_preferences(enable)
        self.start_old()

    def phrase_pack(self):
        self.compose(PHRASE_CODE)
        self.shot("old-phrase-pack")
        words = self.words()[:8]
        self.require(PHRASE_TEXT in words, f"{PHRASE_CODE} gives {words}")
        self.mark_written("phrase-pack")
        self.made["phrase-pack"] = True
        return words

    def symbol_pack(self):
        self.open_page()
        time.sleep(2)
        if "最近复制" in self.on_screen():
            self.tap_any("×")
        self.tap_any("符")
        time.sleep(2)
        for _ in range(8):
            tabs = [(node.get("content-desc"), driver._bounds(node)) for node in self.tree().iter("node")
                    if node.get("package") == self.app and (node.get("content-desc") or "").startswith("符号分类 ")]
            hit = next((b for label, b in tabs if "样本符号" in label), None)
            if hit:
                break
            self.require(tabs, f"no category tabs: {self.on_screen()[:50]}")
            y = (tabs[0][1][1] + tabs[0][1][3]) // 2
            self.sh(f"input swipe 900 {y} 200 {y} 300")
            time.sleep(1)
        self.require(hit, f"no category of the pack: {[label for label, _ in tabs]}")
        self.tap_bounds(hit)
        time.sleep(2)
        self.shot("old-symbol-pack")
        self.require(any("⁂" in x for x in self.on_screen()), f"pack symbols not shown: {self.on_screen()[:50]}")
        self.mark_written("symbol-pack")
        self.made["symbol-pack"] = True
        return True

    def make_batch(self):
        group = self.args.batch
        if group == "shuangpin":
            if self.step("old-shuangpin-scheme", self.choose_shuangpin):
                self.step("old-custom-shuangpin", self.custom_shuangpin)
                self.step("old-nine-key-table", self.nine_key_table)
        elif group == "lists":
            if self.step("old-common-phrase", self.common_phrase):
                self.step("old-phrase-extras", self.phrase_extras)
            clipboard = lambda: self.toggle("clipboard", "我的", "隐私", "本机", "剪贴板历史", authenticate=True)
            if self.step("old-clipboard-on", clipboard):
                self.step("old-clips", lambda: self.twice(self.copy_clips))
                self.step("old-clip-category", self.clipboard_category)
        elif group == "community":
            self.step("old-community-skin", self.community_skin)
            if self.step("old-packs-written", self.packs):
                self.step("old-phrase-pack", self.phrase_pack)
                self.step("old-symbol-pack", self.symbol_pack)
        else:
            super().make_batch()

    # 新版

    def more_checks(self, session):
        def layout():
            stored = self.new_read("files/shuangpin/custom/upgraded.toml")
            return self.require('zh = "i"' in stored and 'ch = "v"' in stored, stored[:400])

        def typed():
            # 只在什么都没上屏、或还停在组字时重打；上了别的汉字就是结果
            for attempt in range(3):
                session.use_layout("qwerty")
                session.open("text")
                time.sleep(3)
                session.type_keys(["v", "h"])
                time.sleep(3)
                self.shot(f"new-custom-shuangpin-{attempt}")
                session.tap_key("space")
                time.sleep(3)
                state = session.state()
                if state["text"] and state["composingStart"] < 0 and not state["text"].isascii():
                    break
            text = state["text"]
            return self.require(text and set(text) & CHANG, f"vh then space gives {state}")
        self.check("custom-shuangpin", "shuangpin-layout", layout)
        self.check("custom-shuangpin", "shuangpin-typed", typed)
        self.check("nine-key-custom", "nine-key-listed",
                   lambda: self.listed_to_user("nine_key_custom", "九键"))
        self.check("phrase-note-category", "common-phrase-journal",
                   lambda: self.in_journal("phrase\tcyy\teecommonphrase\t"))
        self.check("phrase-note-category", "notes-listed", lambda: self.listed_to_user("notes:", "备注"))
        self.check("phrase-note-category", "categories-listed", lambda: self.listed_to_user("categories:", "分类"))
        self.check("clipboard-category", "categorized-clip", lambda: self.require(
            any(CLIPS[0] in x for x in self.clips_stored()), self.clips_stored()))
        self.check("clipboard-category", "clipboard-categories-listed",
                   lambda: self.listed_to_user("clipboard_categories:", "剪贴板分类"))
        self.check("phrase-pack", "phrase-pack-journal",
                   lambda: self.in_journal(f"phrase\t{PHRASE_CODE}\t{PHRASE_TEXT}\t"))
        self.check("community-skin", "skins-listed", lambda: self.listed_to_user("skins:", "自定义皮肤"))
        # 还有没接过来的内容时不给清理入口
        self.check("community-skin", "kept-notice", lambda: self.seek("现在先留着", contains=True, scrolls=12))
        self.check("symbol-pack", "plugins-listed", lambda: self.listed_to_user("plugins:", "插件"))

    def check_kept(self, after):
        """社区皮肤与插件包的旧文件在升级和打开升级页之后原样还在。"""
        for key, name, path in (("community-skin", "skin-file-kept", SKIN_FILE),
                                ("symbol-pack", "symbol-pack-kept", SYMBOL_PACK),
                                ("phrase-pack", "phrase-pack-kept", PHRASE_PACK)):
            entry = f"./{path}"
            self.check(key, name, lambda: self.require(
                self.before.get(entry) and self.before.get(entry) == after.get(entry),
                f"{entry}: {self.before.get(entry)} then {after.get(entry)}"))
