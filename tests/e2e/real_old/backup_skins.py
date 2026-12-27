"""旧版里造几套皮肤再导出备份：备份导入与覆盖安装之后，核“我的皮肤”、预览颜色、选用和结果页。

皮肤是这里现造的。旧版没有皮肤编辑器，界面上能做的是导入一个皮肤文件，照片也随文件进库。
"""
import base64
import json
import struct
import time
import zipfile
import zlib

from batch import Batch
from probe import NAMESPACE, NEW_APP, PAGE_PACKAGE, STATE, Probe, driver

FILE = "e2e-skins.json"
OLD_LIBRARY = f"{STATE}/CustomSkins/library.json"
COLORS, PHOTO = "样本改色", "样本照片"


def picture():
    """小张色带图，做照片皮肤用。"""
    bands = [(200, 40, 40), (220, 210, 40), (40, 110, 200)]
    width, height = 120, 180
    rows = b"".join(b"\x00" + bytes(bands[y * len(bands) // height]) * width for y in range(height))

    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))
    head = struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0)
    png = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", head) + chunk(b"IDAT", zlib.compress(rows, 9)) + chunk(b"IEND", b"")
    return base64.b64encode(png).decode()


def design(**changes):
    value = {"background": 0x2F4A3A, "keyBackground": 0x9CC4A8, "keyForeground": 0x14283C, "accent": 0xC2410C,
             "actionBackground": 0x1D4ED8, "cornerRadius": 8, "borderWidth": 0, "shadow": 0, "pattern": 0,
             "monospaced": False, "keyShape": "capsule", "keyMaterial": "flat", "keyOpacity": 1,
             "patternOpacity": 0.15, "gradientHorizontal": False, "photoShade": 0.25, "photoPosition": 0.5,
             "soundPack": "default", "pressAnimation": "none"}
    value.update(changes)
    return value


def skins():
    return [{"id": "e2e-colors", "name": COLORS, "updated_at": 1700000000000, "design": design()},
            {"id": "e2e-photo", "name": PHOTO, "updated_at": 1700000001000,
             "design": design(background=0x123A5E, keyShape="pebble", photo=picture())}]


class BackupSkins(Probe):
    put = Batch.put
    stop_old = Batch.stop_old
    start_old = Batch.start_old
    require = Batch.require
    new_read = Batch.new_read

    def __init__(self, args):
        super().__init__(args)
        self.written = {}
        self.skins = skins()

    # 旧版

    def preferences(self):
        return json.loads(self.read(f"{STATE}/preferences.json"))["preferences"]

    def old_library(self):
        return json.loads(self.read(OLD_LIBRARY) or "[]")

    def tap_top(self, wanted):
        """同名的有两个时取靠上那个：底部导航也有“我的”。"""
        hits = sorted((bounds[1], bounds) for label, bounds in self.labels() if label == wanted)
        self.require(hits, f"no {wanted!r}: {[label for label, _ in self.labels()][:40]}")
        self.tap_bounds(hits[0][1])
        time.sleep(2)

    def import_in_old(self):
        local = self.private / FILE
        local.write_text(json.dumps(self.skins, ensure_ascii=False) + "\n", encoding="utf-8")
        remote = f"/sdcard/Download/{FILE}"
        self.adb("push", str(local), remote)
        self.sh(f"am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file://{remote}")
        self.home("首页", "皮肤")
        self.tap_top("我的")
        self.shot("old-skins-mine")
        self.dump("old-skins-mine")
        button = next((label for label, _ in self.labels() if "导入" in label), None)
        self.require(button, f"no import button: {[label for label, _ in self.labels()][:40]}")
        self.press(button)
        time.sleep(3)
        self.picker_file(FILE)
        way = self.open_in_picker(FILE)
        time.sleep(4)
        self.shot("old-skins-imported")
        self.dump("old-skins-imported")
        names = [item.get("name") for item in self.old_library()]
        self.require(names == [COLORS, PHOTO], f"the old library holds {names}")
        return way

    def make_skins(self):
        if not self.step("old-skins-import", self.import_in_old):
            def write():
                self.stop_old()
                self.put(OLD_LIBRARY, json.dumps(self.skins, ensure_ascii=False))
                self.start_old()
                self.written["skins"] = "library written by the test in the old format, not imported on its screen"
                self.note("written", self.written)
                return True
            self.step("old-skins-written", write)

        def choose():
            # 浅色用内置“纸白”，深色用自己的改色皮肤
            self.home("首页", "皮肤")
            self.tap_top("内置")
            self.press("纸白")
            time.sleep(3)
            self.shot("old-skin-light-chosen")
            self.press("深色键盘")
            self.tap_top("我的")
            self.shot("old-skins-mine-dark")
            self.dump("old-skins-mine-dark")
            self.tap_bounds(self.seek(COLORS, contains=True))
            time.sleep(3)
            self.shot("old-skin-dark-chosen")
            kept = self.preferences()
            slots = [kept.get("android_keyboard_skin_light"), kept.get("android_keyboard_skin_dark")]
            self.require(slots == ["theme:paper", "design:e2e-colors"], f"the slots are {slots}")
            return slots

        def library():
            stored = self.old_library()
            names = [item.get("name") for item in stored]
            self.require(names == [COLORS, PHOTO], f"the old library holds {names}")
            self.made["skins"] = True
            return {"names": names, "shapes": [item["design"].get("keyShape") for item in stored],
                    "photo_kept": bool(stored[1]["design"].get("photo"))}
        if self.step("old-skins-choose", choose):
            self.step("old-skins-library", library)

    def make_data(self):
        super().make_data()
        self.make_skins()

    def export_backup(self):
        listing = super().export_backup()
        for path in (self.out / "export").glob("*.zip"):
            with zipfile.ZipFile(path) as archive:
                names = archive.namelist()
                found = json.loads(archive.read("skins.json")) if "skins.json" in names else None
            self.note("backup_skins_json", None if found is None else [
                {"name": item.get("name"), "keyShape": item.get("design", {}).get("keyShape"),
                 "photo": bool(item.get("design", {}).get("photo"))} for item in found])
        return listing

    # 新版。self.app 是被核的那个应用

    def app_read(self, path):
        return self.sh(f"cat /data/data/{self.app}/{path} 2>/dev/null")

    def new_library(self):
        index = json.loads(self.app_read("files/keyboard_skins/index.json") or "[]")
        entries = index if isinstance(index, list) else index.get("skins", [])
        return [(entry, json.loads(self.app_read(f"files/keyboard_skins/{entry['file']}"))) for entry in entries]

    def colour_above(self, bounds, colour):
        """名字上方那块预览里，这个颜色占了多少行。"""
        raw = self.device.adb("exec-out", "screencap")
        width, height = struct.unpack("<II", raw[:8])
        pixels = raw[len(raw) - width * height * 4:]
        wanted = colour.to_bytes(3, "big")
        hits = 0
        for y in range(max(0, bounds[1] - 400), bounds[1]):
            at = (y * width + width // 2) * 4
            hits += all(abs(pixels[at + n] - wanted[n]) <= 3 for n in range(3))
        return hits

    def skins_page(self, prefix):
        self.sh(f"am start -W -f 0x10008000 -n {self.app}/{NAMESPACE}.home.SkinsActivity")
        time.sleep(3)
        self.shot(f"{prefix}-skins-top")

    def check_library(self, prefix, photo_expected):
        stored = self.new_library()
        names = [entry["name"] for entry, _ in stored]
        self.require(names == [COLORS, PHOTO], f"my skins holds {names}")
        facts = [{"name": entry["name"], "background": item["design"]["background"],
                  "keyShape": item["design"].get("keyShape"), "photo": bool(item["design"].get("photo"))}
                 for entry, item in stored]
        self.note(f"{prefix}-library", facts)
        wanted = [skin["design"] for skin in self.skins]
        for fact, design_ in zip(facts, wanted):
            self.require(fact["background"] == design_["background"] and fact["keyShape"] == design_["keyShape"],
                         f"{fact} differs from the skin made in the old app")
        self.require(facts[1]["photo"] == photo_expected, f"photo kept: {facts[1]['photo']}, expected {photo_expected}")
        return facts

    def check_page(self, prefix):
        """列出几套、次序、预览颜色。"""
        self.skins_page(prefix)
        rows = {}
        for skin in self.skins:
            name = skin["name"]
            bounds = self.seek(name, contains=True)
            time.sleep(1)
            self.shot(f"{prefix}-skin-{skin['id']}")
            self.dump(f"{prefix}-skin-{skin['id']}")
            bounds = next(b for label, b in self.labels() if label in (name, "✓ " + name))
            rows[name] = self.colour_above(bounds, skin["design"]["background"])
        labels = [label for label, _ in self.labels()]
        positions = {label.replace("✓ ", ""): b[1] for label, b in self.labels()
                     if label.replace("✓ ", "") in (COLORS, PHOTO)}
        if len(positions) == 2:
            self.require(positions[COLORS] < positions[PHOTO], f"order on the page: {positions}")
        self.require(all(hits >= 100 for hits in rows.values()), f"preview colour rows {rows}: {labels}")
        return {"preview_rows": rows, "both_on_one_screen": len(positions) == 2}

    def check_slots(self, prefix):
        stored = self.app_read("shared_prefs/msime_settings.xml")
        chosen = {name: next(iter(part.split("<")[0] for part in stored.split(f'name="{name}">')[1:]), None)
                  for name in ("android.keyboard_skin_light", "android.keyboard_skin_dark")}
        ids = {entry["name"]: entry["id"] for entry, _ in self.new_library()}
        self.require(list(chosen.values()) == ["theme:paper", f"design:{ids.get(COLORS)}"], f"slots {chosen}")
        self.skins_page(prefix)
        self.press("浅色键盘")
        self.seek("✓ 纸白")
        self.shot(f"{prefix}-light-selected")
        self.skins_page(prefix)
        self.press("深色键盘")
        self.seek("✓ " + COLORS, contains=True)
        self.shot(f"{prefix}-dark-selected")
        return chosen

    def check_result_page(self, prefix, sentence):
        self.sh(f"am start -W -f 0x10008000 -n {self.app}/{NAMESPACE}.ime.ReleasedDataActivity")
        time.sleep(3)
        page = []
        for part in range(5):
            self.shot(f"{prefix}-result-{part}")
            page += [label for label, _ in self.labels() if label not in page]
            self.sh("input swipe 540 1600 540 700 300")
            time.sleep(1)
        self.note(f"{prefix}-result-page", page)
        stored = self.app_read("shared_prefs/msime_upgrade.xml")
        self.note(f"{prefix}-upgrade-record", stored[:3000])
        self.require(any(sentence in label for label in page), f"no {sentence!r} on the result page: {page}")
        missed = [label for label in page if "皮肤" in label and ("没有带过来" in label or "没有接过来" in label)]
        self.require(not missed, f"the page says skins were left behind: {missed}")
        return page

    def skin_checks(self, prefix, sentence, photo_expected):
        if "skins" not in self.made:
            def missing():
                raise RuntimeError("unverified: the skins were not made in the old app")
            self.step(f"unverified-{prefix}-skins", missing)
            return
        # 结果页先看：打开过别的页不影响它，但记录要在打开皮肤页之前
        self.step(f"{prefix}-skins-result-page", lambda: self.check_result_page(prefix, sentence))
        self.step(f"{prefix}-skins-library", lambda: self.check_library(prefix, photo_expected))
        self.step(f"{prefix}-skins-page", lambda: self.check_page(prefix))
        self.step(f"{prefix}-skins-selected", lambda: self.check_slots(prefix))

    def verify_import(self):
        super().verify_import()
        old_app, self.app = self.app, PAGE_PACKAGE
        try:
            # 旧版导出的备份本来就不带照片
            self.skin_checks("imported", "备份里的 2 套皮肤已搬过来", photo_expected=False)
        finally:
            self.app = old_app
            self.sh(f"ime enable {self.old_ime}; ime set {self.old_ime}")

    def verify(self):
        super().verify()
        old_app, self.app = self.app, NEW_APP
        try:
            self.skin_checks("upgraded", "皮肤已搬过来", photo_expected=True)
        finally:
            self.app = old_app
