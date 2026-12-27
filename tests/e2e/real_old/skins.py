#!/usr/bin/env python3
"""用已发布的旧安装包拍触屏皮肤参照图。设计是这里现造的，用 root 写进旧版的皮肤库和两个槽位。

产物：designs.json（导出文件的形状，新版用同一批拍）、<设计号>-<面>.png、theme-<id>-<面>.png、compare.json。
"""
import argparse
import base64
import json
import os
import struct
import sys
import time
import traceback
import zlib
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

from probe import PAGE_PACKAGE, STATE, Probe, driver  # noqa: E402


def png(width, height, pixel):
    rows = b"".join(b"\x00" + b"".join(bytes(pixel(x, y)) for x in range(width)) for y in range(height))

    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))
    head = struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0)
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", head) + chunk(b"IDAT", zlib.compress(rows, 9)) + chunk(b"IEND", b"")


def photo():
    """竖长的色带图：比键盘面板高得多，位置取 0、0.5、1 时看得到的色带不同。"""
    bands = [(200, 40, 40), (230, 140, 30), (220, 210, 40), (40, 160, 70), (40, 110, 200), (130, 60, 170)]

    def pixel(x, y):
        colour = bands[y * len(bands) // 900]
        if (x // 50 + y // 50) % 4 == 0:
            return tuple(min(255, c + 45) for c in colour)
        return colour
    return base64.b64encode(png(600, 900, pixel)).decode()


def design(**changes):
    value = {"background": 0xD9E6F2, "keyBackground": 0xFFFFFF, "keyForeground": 0x14283C, "accent": 0xC2410C,
             "actionBackground": 0x1D4ED8, "cornerRadius": 8, "borderWidth": 0, "shadow": 0, "pattern": 0,
             "monospaced": False, "keyShape": "rounded", "keyMaterial": "flat", "keyOpacity": 1,
             "patternOpacity": 0.15, "gradientHorizontal": False, "photoShade": 0.25, "photoPosition": 0.5,
             "soundPack": "default", "pressAnimation": "none"}
    value.update(changes)
    return value


def designs():
    picture = photo()
    gradient = {"background": 0x123A5E, "gradientEnd": 0xE89A5B, "keyForeground": 0x101820}
    return {
        "s01-rounded": design(cornerRadius=14),
        "s02-capsule": design(keyShape="capsule"),
        "s03-ticket": design(keyShape="ticket"),
        "s04-pebble": design(keyShape="pebble"),
        "s05-raised": design(keyMaterial="raised", keyBackground=0x9CC4A8, background=0x2F4A3A),
        "s06-glass": design(keyMaterial="glass", keyBackground=0x7FA7D9, background=0x1B2A44, keyForeground=0xFFFFFF),
        "s07-paper": design(keyMaterial="paper", keyBackground=0xF4EBD9, background=0xD8C9A8),
        "s08-shadow0": design(background=0xE8E8E8, cornerRadius=10),
        "s09-shadow04": design(background=0xE8E8E8, cornerRadius=10, shadow=0.4),
        "s10-dots-vertical": design(pattern=1, patternOpacity=0.5, **gradient),
        "s11-grid-horizontal": design(pattern=2, patternOpacity=0.5, gradientHorizontal=True, **gradient),
        "s12-waves-border": design(pattern=3, patternOpacity=0.4, borderWidth=2, customBorderColor=0x0F766E),
        "s13-photo-top": design(photo=picture, photoPosition=0, keyOpacity=0.7),
        "s14-photo-middle": design(photo=picture, photoShade=0),
        "s15-photo-bottom": design(photo=picture, photoPosition=1, photoShade=0.6, keyOpacity=0.7),
        "s16-opacity025": design(keyOpacity=0.25, borderWidth=1, **gradient),
        "s17-opacity07": design(keyOpacity=0.7, **gradient),
        "s18-monospaced": design(monospaced=True),
    }


SHARDS = {
    "a": ("s01", "s02", "s03", "s04", "s08", "s09"),
    "b": ("s05", "s06", "s07", "s10", "s11", "s12"),
    "c": ("s13", "s14", "s15", "s16", "s17", "s18"),
    "d": (),
}
HANDWRITTEN = ("s06", "s14")
# 跟随系统不算五款之内，浅深各拍一张当底
THEMES = {"d": (("system", False), ("light", False), ("paper", False), ("system", True), ("shuishan", True),
                ("night", True), ("ink", True))}
# 键盘版式：None 表示旧版装好后的原样（全拼 26 键）
NINE = "nine_key"
HANDWRITING = "handwriting"


class Skins(Probe):
    def __init__(self, args):
        super().__init__(args)
        self.failed = []
        self.all = designs()
        self.frames = {}
        self.fresh = None

    def put(self, path, text):
        local = self.private / "put.json"
        local.write_text(text, encoding="utf-8")
        self.adb("push", str(local), "/data/local/tmp/put.json", check=True)
        home = f"/data/data/{self.app}"
        uid = self.sh(f"stat -c %u {home}", check=True)
        folder = path.rsplit("/", 1)[0]
        self.sh(f"mkdir -p {home}/{folder} && cp /data/local/tmp/put.json {home}/{path} && "
                f"chown -R {uid}:{uid} {home}/{folder} && restorecon -R {home}/files", check=True)

    def apply(self, slot, entry, layout=None):
        """停掉旧版、写好槽位与皮肤库、再选回来。"""
        self.sh(f"am force-stop {self.app}")
        document = json.loads(self.read(f"{STATE}/preferences.json"))
        # 版本号不变的话旧版当作已经应用过
        document["revision"] = document.get("revision", 0) + 1
        preferences = document["preferences"]
        names = ("scheme", "last_chinese_scheme", "touch_keyboard_layout", "touch_keyboard_schemes")
        if self.fresh is None:
            self.fresh = {name: preferences[name] for name in names if name in preferences}
        for name in names:
            preferences.pop(name, None)
        preferences.update(json.loads(json.dumps(self.fresh)))
        if layout:
            preferences.update(scheme="quanpin", last_chinese_scheme="quanpin", touch_keyboard_layout=layout)
            schemes = preferences.setdefault("touch_keyboard_schemes", {})
            schemes["selected"] = layout
            schemes["enabled"] = sorted(set(schemes.get("enabled", [])) | {layout})
        preferences["clipboard_history"] = True
        preferences.setdefault("touch_toolbar", {}).update(clipboard=True, emoji=True)
        preferences["android_keyboard_skin_light"] = slot
        preferences["android_keyboard_skin_dark"] = slot
        self.put(f"{STATE}/preferences.json", json.dumps(document, ensure_ascii=False))
        self.put(f"{STATE}/CustomSkins/library.json", json.dumps([entry] if entry else [], ensure_ascii=False))
        self.select_ime()

    def frame(self, name):
        time.sleep(1.5)
        (self.out / f"{name}.png").write_bytes(self.device.adb("exec-out", "screencap", "-p"))
        raw = self.device.adb("exec-out", "screencap")
        width, height = struct.unpack("<II", raw[:8])
        pixels = raw[len(raw) - width * height * 4:]
        # 只比键盘区：状态栏的时钟和应用里的光标每次都可能不同
        self.frames[name] = pixels[1544 * width * 4:2274 * width * 4]
        print(f"SHOT {name}", flush=True)

    def press_label(self, wanted):
        found = dict(self.labels())
        if wanted not in found and "最近复制" in found and "×" in found:
            self.tap_bounds(found["×"])
            time.sleep(1.5)
        found = self.labels()
        hit = next((b for label, b in found if label == wanted), None) or next(
            (b for label, b in found if wanted in label), None)
        if not hit:
            raise RuntimeError(f"no {wanted!r} on the keyboard: {[label for label, _ in found][:60]}")
        self.tap_bounds(hit)
        time.sleep(1.5)

    def reopen(self):
        self.sh("input keyevent KEYCODE_BACK")
        time.sleep(1)
        self.open_page()
        time.sleep(1.5)

    def part(self, name, action):
        try:
            action()
        except Exception:
            traceback.print_exc()
            self.failed.append(name)
            self.shot(f"failed-{name}")
            self.dump(f"failed-{name}")

    def panels(self, name):
        def full():
            self.open_page()
            time.sleep(2)
            self.frame(f"{name}-26-idle")
            self.dump(f"{name}-26-idle")
            table = self.key_table(sorted(set("nihao")))
            for key in "nihao":
                self.tap_bounds(table[key])
                time.sleep(0.3)
            self.frame(f"{name}-26-composing")
        self.part(f"{name}-26", full)
        for panel, label in (("symbols", "符"), ("emoji", "☺"), ("clipboard", "剪贴板")):
            def shoot(panel=panel, label=label):
                self.reopen()
                self.press_label(label)
                self.frame(f"{name}-{panel}")
            self.part(f"{name}-{panel}", shoot)

    def other_layout(self, name, slot, entry, layout, kind):
        def shoot():
            self.apply(slot, entry, layout)
            self.open_page()
            time.sleep(4)
            self.frame(f"{name}-{kind}")
            self.dump(f"{name}-{kind}")
        self.part(f"{name}-{kind}", shoot)

    def one_design(self, key, value):
        short = key.split("-")[0]
        entry = {"id": short, "name": key, "updated_at": 1, "design": value}
        slot = f"design:{short}"
        self.part(f"{key}-apply", lambda: self.apply(slot, entry))
        self.panels(key)
        self.other_layout(key, slot, entry, NINE, "nine")
        if short in HANDWRITTEN:
            self.other_layout(key, slot, entry, HANDWRITING, "handwriting")
        kept = json.loads(self.read(f"{STATE}/preferences.json"))["preferences"]
        if kept.get("android_keyboard_skin_light") != slot:
            self.failed.append(f"{key}-slot-not-kept")
            print(f"slot after shooting: {kept.get('android_keyboard_skin_light')!r}", flush=True)

    def differ(self, first, second):
        a, b = self.frames.get(first), self.frames.get(second)
        if a is None or b is None:
            return {"pair": [first, second], "missing": True}
        changed = [i for i in range(0, len(a), 4) if a[i:i + 3] != b[i:i + 3]]
        most = max((abs(a[i + k] - b[i + k]) for i in changed for k in range(3)), default=0)
        return {"pair": [first, second], "pixels": len(a) // 4, "different": len(changed), "max_step": most}

    def compare(self):
        """阴影两套只差 shadow。s08 再拍一遍当量具的底噪，s01 当“看得出差别”的对照。"""
        entry = {"id": "s08", "name": "s08-shadow0", "updated_at": 1, "design": self.all["s08-shadow0"]}
        self.apply("design:s08", entry)
        self.open_page()
        time.sleep(3)
        self.frame("s08-shadow0-26-idle-again")
        result = {"shadow": self.differ("s08-shadow0-26-idle", "s09-shadow04-26-idle"),
                  "shadow_nine": self.differ("s08-shadow0-nine", "s09-shadow04-nine"),
                  "noise": self.differ("s08-shadow0-26-idle", "s08-shadow0-26-idle-again"),
                  "control": self.differ("s08-shadow0-26-idle", "s01-rounded-26-idle")}
        (self.out / "compare.json").write_text(json.dumps(result, ensure_ascii=False, indent=1), encoding="utf-8")
        print(f"COMPARE {json.dumps(result, ensure_ascii=False)}", flush=True)

    def run(self):
        (self.out / "designs.json").write_text(json.dumps(
            [{"id": key.split("-")[0], "name": key, "updated_at": 1, "design": value}
             for key, value in self.all.items()], ensure_ascii=False) + "\n", encoding="utf-8")
        if not self.device.become_root():
            raise RuntimeError("adb root not available")
        driver.use_chinese(self.device)
        self.device.become_root()
        self.sh("svc power stayon true; settings put global window_animation_scale 0; "
                "settings put global transition_animation_scale 0; settings put global animator_duration_scale 0; "
                "settings put secure show_ime_with_hard_keyboard 1; cmd uimode night no")
        driver.settle(self.device)
        self.adb("install", "--no-incremental", "-r", "-t", str(Path(self.args.page).resolve()), check=True)
        self.adb("install", "--no-incremental", "-r", str(Path(self.args.old).resolve()), check=True)
        self.select_ime()
        self.onboarding()
        self.open_page()
        time.sleep(3)
        self.part("clips", self.copy_clips)
        wanted = SHARDS[self.args.shard]
        for key, value in self.all.items():
            if key.split("-")[0] in wanted:
                self.one_design(key, value)
        if self.args.shard == "a":
            self.part("compare", self.compare)
        for theme, dark in THEMES.get(self.args.shard, ()):
            name = f"theme-{theme}-{'dark' if dark else 'light'}"

            def shoot(theme=theme, dark=dark, name=name):
                self.sh(f"cmd uimode night {'yes' if dark else 'no'}")
                self.apply(f"theme:{theme}", None)
                self.panels(name)
                self.other_layout(name, f"theme:{theme}", None, NINE, "nine")
            self.part(name, shoot)
        self.sh("logcat -d -b crash >/data/local/tmp/crash.txt")
        (self.out / "crash.txt").write_text(self.sh("cat /data/local/tmp/crash.txt"), encoding="utf-8")
        print(f"SUMMARY failed: {self.failed}", flush=True)
        return 1 if self.failed else 0


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--shard", required=True, choices=sorted(SHARDS))
    parser.add_argument("--old", required=True, help="已核对过 sha256 的旧包")
    parser.add_argument("--page", required=True, help="本仓的调试包，只用它的测试页")
    parser.add_argument("--out", required=True)
    parser.add_argument("--adb", default="adb")
    parser.add_argument("-s", "--serial", default=os.environ.get("ANDROID_SERIAL"))
    args = parser.parse_args()
    args.label = f"skins-{args.shard}"
    driver.require_owned(args.serial, os.environ)
    return Skins(args).run()


if __name__ == "__main__":
    sys.exit(main())
