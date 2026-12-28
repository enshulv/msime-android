#!/usr/bin/env python3
"""两组画像：换皮肤的人（skins）、翻设置的人（settings）。用法同 day.py。"""
import json
import re
import sys
import tempfile
import time
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

import day
import driver
import pixels

APP = driver.PACKAGE
NAMESPACE = "app.msime.android"
ROOT = Path(__file__).resolve().parents[3]
PAGES = ("LANGUAGE", "CANDIDATES", "KEYBOARD", "APPEARANCE", "VOICE", "ONLINE", "DATA", "HARDWARE", "ABOUT")


# 通用界面操作

def labels(s, anywhere=False):
    out = []
    for node in s.dump().iter("node"):
        if not anywhere and node.get("package") != APP:
            continue
        label = node.get("text") or node.get("content-desc")
        if label:
            out.append((label, node))
    return out


def swipe_up(d):
    d.shell("input swipe 540 1700 540 800 400")
    time.sleep(1)


def seek(s, wanted, scrolls=10, anywhere=False, contains=False, seconds=None):
    """找文字等于（contains 时含）wanted 的节点，找不到往下滚。"""
    for attempt in range(scrolls + 1):
        found = labels(s, anywhere)
        for label, node in found:
            if (wanted in label) if contains else label == wanted:
                if driver._bounds(node)[3] > 0:
                    return node
        if attempt < scrolls:
            swipe_up(s.device)
    raise AssertionError(f"no {wanted!r} on screen: {[x for x, _ in found][:40]}")


def press(s, wanted, **kw):
    s._tap_node(seek(s, wanted, **kw))
    time.sleep(2)


def press_row(s, wanted):
    """设置页里小节标题常和它下面那一行同名（“键盘主题”），点这一屏里靠下的那个。"""
    for _ in range(10):
        hits = [n for label, n in labels(s) if label in wanted]
        if hits:
            s._tap_node(max(hits, key=lambda n: driver._bounds(n)[1]))
            time.sleep(2)
            return
        swipe_up(s.device)
    raise AssertionError(f"no row {wanted}: {[x for x, _ in labels(s)][:40]}")


def settings(s, page=None):
    extra = f" --es page {page}" if page else ""
    s.device.shell(f"am start -W -f 0x10008000 -n {driver.SETTINGS}{extra}")
    time.sleep(3)


def component(s, name):
    s.device.shell(f"am start -W -f 0x10008000 -n {APP}/{NAMESPACE}{name}")
    time.sleep(3)


def push(d, name, data):
    with tempfile.TemporaryDirectory() as folder:
        local = Path(folder) / name
        local.write_bytes(data)
        d.adb("push", str(local), f"/sdcard/Download/{name}")
    d.shell(f"am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/{name}")


def pick_file(s, name):
    """系统文件选择器：先在“最近”里找，没有就从侧栏进“下载”。"""
    time.sleep(3)

    def find():
        return next((n for label, n in labels(s, True) if label == name), None)

    for opener in (None, "显示根目录", "下载"):
        if opener:
            hit = next((n for label, n in labels(s, True) if label == opener), None)
            if hit is not None:
                s._tap_node(hit)
                time.sleep(2)
        hit = find()
        if hit is not None:
            s._tap_node(hit)
            time.sleep(4)
            return
    s.shot(f"picker-without-{name}")
    raise AssertionError(f"{name} is not in the picker: {[x for x, _ in labels(s, True)][:40]}")


def night(s, on):
    s.device.shell(f"cmd uimode night {'yes' if on else 'no'}")
    time.sleep(2)


def keyboard_pixels(s):
    s._nodes = {}
    return pixels.region(pixels.screen(s.device), s.bounds("keyboard_view", refresh=True))


def fresh_page(s, field="multiline"):
    s.device.shell(f"am force-stop {APP}")
    s.device.shell(f"ime enable {s.ime}; ime set {s.ime}")
    s._nodes = {}
    s.open(field)
    time.sleep(2)


# 换皮肤的人

def skins(run):
    d = run.device
    s = run.use()
    state = {}

    def type_nihao(label):
        run.open("multiline")
        run.say("nihao", "你好")
        s.shot(label)

    def baseline():
        for dark, name in ((False, "light"), (True, "dark")):
            night(s, dark)
            fresh_page(s)
            state[name] = keyboard_pixels(s)
            type_nihao(f"before-{name}")
        night(s, False)
        return {"light_vs_dark": pixels.differing(state["light"], state["dark"])}

    def import_skins():
        push(d, "e2e-skins.json", pixels.skin_file())
        settings(s, "APPEARANCE")
        press(s, "我的皮肤")
        press(s, "深色键盘", scrolls=0)
        press(s, "导入皮肤文件")
        pick_file(s, "e2e-skins.json")
        said = [x for x, _ in labels(s)]
        s.shot("skins-imported")
        assert any("新增 2 套" in x for x in said), said
        press(s, "关闭", scrolls=0)

    def choose_dark():
        component(s, ".home.SkinsActivity")
        press(s, "深色键盘", scrolls=0)
        press(s, "e2eskin")
        seek(s, "✓ e2eskin", scrolls=0)
        s.shot("skins-dark-chosen")
        light = s.pref("android.keyboard_skin_light")
        dark = s.pref("android.keyboard_skin_dark")
        assert str(dark).startswith("design:") and not light, f"light={light!r} dark={dark!r}"
        press(s, "浅色键盘", scrolls=0)
        s.shot("skins-light-page")
        assert not any(x.startswith("✓ e2e") for x, _ in labels(s)), "a custom skin is ticked on the light side"
        return {"light": light, "dark": dark}

    def check_sides(label):
        night(s, False)
        fresh_page(s)
        light = keyboard_pixels(s)
        s.shot(f"{label}-light")
        night(s, True)
        fresh_page(s)
        dark = keyboard_pixels(s)
        s.shot(f"{label}-dark")
        night(s, False)
        seen = {"light_changed": pixels.differing(state["light"], light),
                "light_magenta": pixels.share_of(light, pixels.MAGENTA),
                "dark_magenta": pixels.share_of(dark, pixels.MAGENTA)}
        assert seen["light_magenta"] < 0.01 and seen["light_changed"] < 0.03 and seen["dark_magenta"] > 0.05, seen
        return seen

    def type_with_skin():
        night(s, True)
        fresh_page(s)
        type_nihao("skin-typing")
        run.keys("shijie")
        time.sleep(1)
        s.shot("skin-composing")
        run.tap("space")
        run.expect("你好世界")

    def to_layout(value):
        """和用户一样从设置页换键盘布局。"""
        settings(s, "KEYBOARD")
        press(s, "键盘布局")
        s.shot("layout-choices")
        wanted = {1: "九宫格", 0: "26键"}[value]
        press(s, wanted, scrolls=0)
        assert s.pref("keyboard_type") in ((str(value),) if value else ("0", None)), s.pref("keyboard_type")
        return wanted

    def nine_typing():
        night(s, True)
        s.use_layout("nine")
        fresh_page(s)
        run.say("64426", "你好")
        s.shot("skin-nine")

    def panels_and_rotation():
        night(s, True)
        fresh_page(s)
        s.toolbar("emoji")
        time.sleep(2)
        s.shot("skin-emoji")
        fresh_page(s)
        s.toolbar("menu")
        time.sleep(2)
        s.shot("skin-menu")
        fresh_page(s)
        day.turn(run, True)
        try:
            s.shot("skin-landscape")
            share = pixels.share_of(keyboard_pixels(s), pixels.MAGENTA)
            s.toolbar("menu")
            time.sleep(2)
            s.shot("skin-landscape-menu")
        finally:
            day.turn(run, False)
        s.shot("skin-portrait-again")
        assert share > 0.05, f"landscape magenta {share}"
        assert not s.crashes(), s.crashes()[:600]

    def install_pack():
        night(s, False)
        push(d, "e2e-phrases.zip", pixels.phrase_pack())
        settings(s, "DATA")
        press(s, "我的插件")
        press(s, "导入插件包")
        pick_file(s, "e2e-phrases.zip")
        s.shot("pack-imported")
        press(s, "启用", scrolls=0)
        seek(s, "已启用", contains=True, scrolls=0)
        s.shot("pack-enabled")

    def phrase(label):
        def action():
            night(s, False)
            s.use_layout("qwerty")
            fresh_page(s, "text")
            s.menu_item("快捷模式")
            s._tap_node(s.scroll_to("快捷短语 K"))
            s._nodes = {}
            time.sleep(1)
            s.type_keys(list("zzbk"))
            time.sleep(2)
            s.shot(f"{label}-phrase")
            s.candidate(0)
            run.expect("e2epackphrase")
        return action

    def export():
        settings(s, "DATA")
        press(s, "备份与恢复")
        s.shot("backup-page")
        d.shell("rm -f /sdcard/Download/msime-backup*.zip", check=False)
        press(s, "导出备份")
        time.sleep(3)
        s.shot("backup-save-dialog")
        press(s, "保存", scrolls=0, anywhere=True)
        time.sleep(10)
        said = [x for x, _ in labels(s)]
        s.shot("backup-exported")
        # /sdcard 是链接，不带斜杠 find 不会进去
        found = d.shell("find /sdcard/ -name 'msime-backup*.zip'").split()
        assert found, f"no backup file; page says {said}"
        state["backup"] = found[0]
        local = run.out / "backup.zip"
        d.adb("pull", found[0], str(local))
        with zipfile.ZipFile(local) as archive:
            names = archive.namelist()
        assert "skins/index.json" in names and any(n.startswith("packs/phrase_table/") for n in names), names
        return {"said": said, "entries": names}

    def wipe():
        d.shell(f"pm clear {APP}")
        time.sleep(5)
        d.shell(f"ime enable {s.ime}; ime set {s.ime}")
        component(s, ".home.SkinsActivity")
        s.shot("after-clear-skins")
        assert not any("e2e" in x for x, _ in labels(s)), "skins survived clearing the data"

    def restore():
        settings(s, "DATA")
        press(s, "备份与恢复")
        press(s, "导入备份")
        pick_file(s, Path(state["backup"]).name)
        driver.wait_for("import finished", lambda: any("导入完成" in x or "没有导入" in x or "无法导入" in x
                                                       for x, _ in labels(s)), 180)
        said = [x for x, _ in labels(s)]
        s.shot("restored")
        assert any("导入完成" in x for x in said), said
        return said

    def lists_after_restore():
        component(s, ".home.SkinsActivity")
        press(s, "深色键盘", scrolls=0)
        seek(s, "✓ e2eskin")
        seek(s, "e2ephoto")
        s.shot("restored-skins")
        component(s, ".home.PacksActivity")
        listed = [x for x, _ in labels(s)]
        s.shot("restored-packs")
        assert "e2ephrases" in listed and any("已启用" in x for x in listed), listed
        return listed

    def photo_skin():
        component(s, ".home.SkinsActivity")
        press(s, "深色键盘", scrolls=0)
        press(s, "e2ephoto")
        s.shot("photo-chosen")
        night(s, True)
        fresh_page(s)
        type_nihao("photo-typing")
        night(s, False)

    run.step("type-before-any-skin", baseline)
    run.step("import-skin-file", import_skins)
    run.step("choose-for-dark-only", choose_dark)
    run.step("sides-after-choosing", lambda: check_sides("skinned"))
    run.step("type-with-skin", type_with_skin)
    run.step("switch-to-nine-in-settings", lambda: to_layout(1))
    run.step("nine-keys-with-skin", nine_typing)
    run.step("emoji-menu-rotation", panels_and_rotation)
    run.step("switch-back-to-26", lambda: to_layout(0))
    s.use_layout("qwerty")
    run.step("import-plugin-pack", install_pack)
    run.step("pack-phrase", phrase("before"))
    run.step("export-backup", export)
    run.step("clear-app-data", wipe)
    run.step("import-backup", restore)
    s.use_layout("qwerty")
    run.step("skins-and-packs-after-restore", lists_after_restore)
    run.step("sides-after-restore", lambda: check_sides("restored"))
    run.step("pack-phrase-after-restore", phrase("after"))
    run.step("photo-skin-after-restore", photo_skin)


# 翻设置的人

TRADITIONAL_TITLES = {"键盘主题": {"鍵盤主題"}, "键盘布局": {"鍵盤佈局", "鍵盤布局"}}

def simplified_only():
    """OpenCC 单字表里“自己不是自己的繁体写法”的字：繁体页面上出现就是没转。"""
    out = set()
    for line in (ROOT / "app/src/main/assets/opencc/STCharacters.txt").read_text(encoding="utf-8").splitlines():
        if line and not line.startswith("#"):
            key, _, values = line.partition("\t")
            if values and key not in values.split():
                out.add(key)
    # 单字表把“群”记作“羣”的简体，台湾和香港都写“群”
    return out - {"群"}


def external_pages():
    android = "{http://schemas.android.com/apk/res/android}"
    tree = ET.parse(ROOT / "app/src/main/AndroidManifest.xml")
    return [a.get(android + "name") for a in tree.iter("activity")
            if any(x.get(android + "name") == "app.msime.android.action.SETTINGS_ENTRY" for x in a.iter("action"))]


def walk(run, s, name, seen):
    """从当前页顶一直滚到底，记下每屏的字、读屏说明和点不了的节点。"""
    previous = None
    for number in range(30):
        time.sleep(0.5)
        current = []
        for node in s.dump().iter("node"):
            if node.get("package") != APP:
                continue
            text, described = node.get("text") or "", node.get("content-desc") or ""
            if text or described:
                current.append((text, described, node.get("enabled") == "true"))
        if current == previous:
            break
        previous = current
        s.shot(f"{name}-{number:02d}")
        for item in current:
            seen.setdefault(item, f"{name}-{number:02d}")
        swipe_up(s.device)


def settings_person(run):
    d = run.device
    s = run.use()
    simple = simplified_only()
    collected = {}

    def walk_all(mode):
        seen = {}
        collected[mode] = seen
        for page in PAGES:
            def one(page=page):
                settings(s, page)
                walk(run, s, f"{mode}-{page}", seen)
                assert not s.crashes(), s.crashes()[:600]
            run.step(f"{mode}-page-{page}", one)
        run.step(f"{mode}-category-list", lambda: (settings(s), walk(run, s, f"{mode}-CATEGORIES", seen)))
        for name in external_pages():
            def other(name=name):
                component(s, name)
                walk(run, s, f"{mode}-{name.rsplit('.', 1)[1]}", seen)
                assert not s.crashes(), s.crashes()[:600]
            run.step(f"{mode}-entry-{name.rsplit('.', 1)[1]}", other)
        run.step(f"{mode}-home", lambda: (component(s, ".home.HomeActivity"), walk(run, s, f"{mode}-HOME", seen)))
        for page, title in (("APPEARANCE", "键盘主题"), ("KEYBOARD", "键盘布局")):
            def dialog(page=page, title=title):
                settings(s, page)
                wanted = {title} if mode == "simplified" else TRADITIONAL_TITLES[title]
                press_row(s, wanted)
                walk(run, s, f"{mode}-dialog-{page}", seen)
                d.shell("input keyevent KEYCODE_BACK")
            run.step(f"{mode}-dialog-{page}", dialog)

    def report(mode):
        seen = collected[mode]
        greyed = sorted({(where.rsplit("-", 1)[0], desc) for (text, desc, on), where in seen.items()
                         if "不可用" in desc})
        for where, desc in greyed:
            print(f"GREY {mode} {where}: {desc}", flush=True)
        left = []
        if mode == "traditional":
            for (text, desc, on), where in seen.items():
                for value in (text, desc):
                    chars = sorted(set(value) & simple)
                    if chars:
                        left.append({"at": where, "chars": "".join(chars), "text": value[:120]})
            for item in left:
                print(f"SIMPLIFIED {item['at']} [{item['chars']}] {item['text']}", flush=True)
        (run.out / f"{mode}-texts.json").write_text(
            json.dumps([[w, t, c, on] for (t, c, on), w in seen.items()], ensure_ascii=False), "utf-8")
        return {"texts": len(seen), "greyed": len(greyed), "not_converted": len(left)}

    walk_all("simplified")
    run.step("simplified-report", lambda: report("simplified"))
    run.step("turn-on-traditional-pages", lambda: (s.toggle_setting(
        "APPEARANCE", "appearance.settings_traditional", "appearance.settings_traditional", "true"), time.sleep(8)))
    walk_all("traditional")

    def traditional_report():
        seen = report("traditional")
        assert not seen["not_converted"], seen
        return seen
    run.step("traditional-report", traditional_report)

    def off():
        d.shell(f"am force-stop {APP}")
        d.run_as("cat > shared_prefs/msime_settings.xml", data=driver.prefs_xml({}))
    run.step("turn-traditional-off", off)

    def choose_theme(label):
        settings(s, "APPEARANCE")
        press_row(s, {"键盘主题"})
        press(s, label, scrolls=8)

    def border(on):
        if (s.pref("key_border") == "true") != on:
            s.toggle_setting("APPEARANCE", "android.key_border", "key_border", "true" if on else "false")

    for number, label in enumerate(("水杉", "浅色", "纸白", "夜青", "墨", "Material Light", "Nord Dark", "AMOLED 黑",
                                    "宣纸", "透明深色")):
        def theme(number=number, label=label):
            choose_theme(label)
            seen = {}
            for on in (False, True):
                border(on)
                fresh_page(s)
                seen[on] = keyboard_pixels(s)
                s.shot(f"theme-{number:02d}-border-{'on' if on else 'off'}")
            changed = pixels.differing(seen[False], seen[True])
            assert changed > 0.005, f"{label}: the border changes nothing ({changed})"
            return {"theme": label, "stored": s.pref("keyboard_theme"), "changed_by_border": changed}
        run.step(f"key-border-theme-{number:02d}", theme)


day.SCENARIOS.update({"skins": skins, "settings": settings_person})

if __name__ == "__main__":
    sys.exit(day.main())
