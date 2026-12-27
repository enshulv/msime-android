#!/usr/bin/env python3
"""扩展词库页的拍图：浅深两种模式各拍一遍，末尾加一张 1.3 倍字号。

    bash tests/e2e/emulator.sh python3 tests/e2e/seed_shots.py --apk app.apk --out results

产物：<light|dark>-<empty|progress|two-sources|switched-off|delete-confirm>.png、large-font-<tabs-start|two-sources>.png。
"""
import argparse
import os
import sys
import tempfile
import time
import traceback
import xml.etree.ElementTree as ET
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

import driver  # noqa: E402

ACTIVITY = driver.PACKAGE + "/app.msime.android.dictionary.DictionaryActivity"
TAB = "扩展词库"
IMPORT = "导入扩展词库"
DOWNLOADS = "/sdcard/Download"
SYLLABLES = ("shui", "shu", "shi", "song", "shuo", "sao", "san", "sen")
HANZI = "水书诗松说扫三森"
BIG_WORDS = 200000


def small(words):
    return "".join(f"{word}\t{code}\t{weight}\n" for word, code, weight in words)


def big(count):
    lines = []
    for index in range(count):
        digits = [(index >> shift) % 8 for shift in (0, 3, 6, 9, 12, 15)]
        word = "".join(HANZI[d] for d in digits)
        code = " ".join(SYLLABLES[d] for d in digits)
        lines.append(f"{word}\t{code}\t{index % 1000 + 1}\n")
    return "".join(lines)


FILES = {
    "植物名.txt": small([("水杉塔", "shui shan ta", 60), ("银杏叶", "yin xing ye", 50)]),
    "大词库.txt": big(BIG_WORDS),
}


class Screen:
    def __init__(self, device, out):
        self.d, self.out = device, out

    def tree(self):
        out = self.d.shell("uiautomator dump --windows /sdcard/seed.xml >/dev/null 2>&1; "
                           "cat /sdcard/seed.xml; rm /sdcard/seed.xml", check=False)
        out = out if isinstance(out, str) else out.decode("utf-8", "replace")
        try:
            return ET.fromstring(out[out.index("<?xml"):])
        except (ValueError, ET.ParseError):
            return ET.Element("displays")

    def nodes(self, matches):
        return [n for n in self.tree().iter("node") if matches(n)]

    def find(self, text=None, desc=None, contains=None):
        def matches(n):
            if text is not None:
                return n.get("text", "").casefold() == text.casefold()
            if desc is not None:
                return n.get("content-desc", "") == desc
            return contains in n.get("text", "")
        found = self.nodes(matches)
        return found[0] if found else None

    def wait(self, what, probe, seconds=60):
        deadline = time.monotonic() + seconds
        while time.monotonic() < deadline:
            node = probe()
            if node is not None:
                return node
            time.sleep(1)
        raise RuntimeError(f"等不到 {what}")

    def tap(self, node):
        x0, y0, x1, y1 = driver._bounds(node)
        self.d.shell(f"input tap {(x0 + x1) // 2} {(y0 + y1) // 2}")
        time.sleep(1)

    def shoot(self, name):
        time.sleep(1)
        (self.out / f"{name}.png").write_bytes(self.d.adb("exec-out", "screencap", "-p"))
        print(f"SHOT {name}", flush=True)

    def launch(self):
        self.d.shell(f"am force-stop {driver.PACKAGE}")
        self.d.shell(f"am start -W -n {ACTIVITY}")
        time.sleep(3)

    def open_page(self):
        self.launch()
        self.choose_seed_tab()

    def choose_seed_tab(self):
        for _ in range(4):
            tab = self.find(text=TAB)
            if tab is not None:
                self.tap(tab)
                chosen = self.find(text=TAB)
                if chosen is None or chosen.get("selected") != "true":
                    raise RuntimeError("点了扩展词库页签但没有选中")
                return
            bar = self.wait("页签栏", self.tab_bar)
            x0, y0, x1, y1 = driver._bounds(bar)
            middle = (y0 + y1) // 2
            self.d.shell(f"input swipe {x1 - 50} {middle} {x0 + 50} {middle} 300")
            time.sleep(1)
        raise RuntimeError("滑到头也没有扩展词库页签")

    def tab_bar(self):
        found = self.nodes(lambda n: n.get("resource-id", "").endswith(":id/dictionary_tabs"))
        return found[0] if found else None

    def pick(self, name):
        self.tap(self.wait("导入按钮", lambda: self.find(text=IMPORT)))
        time.sleep(3)
        if self.find(text=name) is None:
            roots = self.find(desc="显示根目录") or self.find(desc="Show roots")
            if roots is not None:
                self.tap(roots)
                downloads = self.wait("下载目录", lambda: self.find(text="下载") or self.find(text="Downloads"))
                self.tap(downloads)
        self.tap(self.wait(name, lambda: self.find(text=name)))

    def close_report(self):
        self.tap(self.wait("导入结果的关闭", lambda: self.find(text="关闭"), 600))


def push_files(device):
    with tempfile.TemporaryDirectory() as folder:
        for name, content in FILES.items():
            local = Path(folder) / name
            local.write_text(content, encoding="utf-8")
            device.adb("push", str(local), f"{DOWNLOADS}/{name}", timeout=600)
            device.shell(f"am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE "
                         f"-d 'file://{DOWNLOADS}/{name}'")


def menu_button(screen):
    def found():
        named = screen.nodes(lambda n: n.get("content-desc") in ("更多选项", "More options"))
        return named[0] if named else None
    return found


def walk(screen, mode):
    screen.d.shell(f"cmd uimode night {'yes' if mode == 'dark' else 'no'}")
    screen.d.shell(f"pm clear {driver.PACKAGE}")
    screen.open_page()
    screen.shoot(f"{mode}-empty")
    screen.pick("植物名.txt")
    screen.close_report()
    screen.pick("大词库.txt")
    for shot in range(5):
        (screen.out / f"{mode}-progress-{shot}.png").write_bytes(screen.d.adb("exec-out", "screencap", "-p"))
    screen.close_report()
    screen.wait("两份来源", lambda: screen.find(contains="大词库"), 120)
    time.sleep(8)
    screen.shoot(f"{mode}-two-sources")
    switches = screen.nodes(lambda n: n.get("checkable") == "true" and n.get("package") == driver.PACKAGE)
    screen.tap(switches[0])
    screen.shoot(f"{mode}-switched-off")
    screen.tap(screen.wait("来源行", lambda: screen.find(contains="植物名")))
    time.sleep(3)
    described = [(n.get("class", "").split(".")[-1], n.get("content-desc", ""), n.get("bounds"))
                 for n in screen.nodes(lambda n: n.get("content-desc") and n.get("package") == driver.PACKAGE)]
    print(f"DESCRIBED {described}", flush=True)
    screen.tap(screen.wait("菜单", menu_button(screen)))
    screen.tap(screen.wait("删除词库", lambda: screen.find(text="删除词库")))
    question = screen.wait("删除确认", lambda: screen.find(contains="一起删除"))
    print(f"QUESTION {question.get('text')}", flush=True)
    screen.shoot(f"{mode}-delete-confirm")
    screen.d.shell("input keyevent KEYCODE_BACK")
    time.sleep(1)
    if screen.find(contains="水杉塔") is None:
        raise RuntimeError("取消之后词条不在了")
    screen.tap(screen.wait("菜单", menu_button(screen)))
    screen.tap(screen.wait("删除词库", lambda: screen.find(text="删除词库")))
    buttons = screen.nodes(lambda n: n.get("resource-id", "") == "android:id/button1")
    if not buttons:
        raise RuntimeError("确认框没有确定按钮")
    screen.tap(buttons[0])
    screen.wait("来源列表", lambda: screen.find(text="导入扩展词库"))
    time.sleep(3)
    if screen.find(contains="植物名") is not None or screen.find(contains="大词库") is None:
        raise RuntimeError("删错了或没删掉")
    screen.shoot(f"{mode}-deleted")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apk", required=True)
    parser.add_argument("--out", required=True)
    parser.add_argument("--adb", default="adb")
    parser.add_argument("-s", "--serial", default=os.environ.get("ANDROID_SERIAL"))
    args = parser.parse_args()
    driver.require_owned(args.serial, os.environ)
    out = Path(args.out).resolve()
    out.mkdir(parents=True, exist_ok=True)
    device = driver.Device(args.adb, args.serial)
    device.become_root()
    driver.use_chinese(device)
    device.become_root()
    device.shell("svc power stayon true; settings put global window_animation_scale 0; "
                 "settings put global transition_animation_scale 0; settings put global animator_duration_scale 0")
    driver.settle(device)
    device.adb("install", "--no-incremental", "-r", "-t", str(Path(args.apk).resolve()), timeout=600)
    push_files(device)
    screen = Screen(device, out)
    failed = []
    for mode in ("light", "dark"):
        try:
            walk(screen, mode)
        except Exception:
            traceback.print_exc()
            failed.append(mode)
            screen.shoot(f"failed-{mode}")
    try:
        device.shell("cmd uimode night no; settings put system font_scale 1.3")
        screen.launch()
        screen.shoot("large-font-tabs-start")
        screen.choose_seed_tab()
        screen.shoot("large-font-two-sources")
    except Exception:
        traceback.print_exc()
        failed.append("large-font")
        screen.shoot("failed-large-font")
    finally:
        device.shell("settings put system font_scale 1.0")
    print(f"SUMMARY failed: {failed}", flush=True)
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
