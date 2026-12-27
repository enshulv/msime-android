#!/usr/bin/env python3
"""整屏高输入法窗口的修前修后对照。每步记数字和截图，数字以 `M ` 开头打到日志。

    bash tests/e2e/emulator.sh python3 tests/e2e/personas/window.py --apk app-debug.apk --out results

手动工具。Android 10 上读不到键盘窗口的节点，一直等不到就绪，只能看截图。
"""
import argparse
import json
import os
import re
import sys
import time
import traceback
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
sys.path.insert(0, str(Path(__file__).resolve().parent))

import driver  # noqa: E402
import keyboard  # noqa: E402
from day import Day  # noqa: E402

APP = driver.PACKAGE
PAGES = ("multiline_bar", "pan_bottom", "edge_bottom", "web_page")
NINE = {"keyboard_type": 1}


def measure(label, **values):
    print("M " + json.dumps({"at": label, **values}, ensure_ascii=False), flush=True)
    return values


def ime_window(d):
    dump = d.shell("dumpsys window windows", check=False)
    block = re.search(r"Window #\d+ Window\{\w+ u\d+ InputMethod\}.*?(?=\n\s*Window #\d+ |\Z)", dump, re.S)
    if not block:
        return {}
    text = block.group(0)
    frame = re.search(r"(?:mFrame=|\bframe=)\[(-?\d+),(-?\d+)\]\[(\d+),(\d+)\]", text)
    given = re.search(r"mGivenContentInsets=\[(\d+),(\d+)\]", text)
    region = re.search(r"touchable region=([^\n]+)", text)
    asked = re.search(r"Requested w=\d+ h=(\d+)", text)
    display = re.search(r"display=\[\d+,(\d+)\]\[\d+,(\d+)\]", text)
    found = {"visible": "mHasSurface=true" in text}
    if asked and display:
        found["short"] = int(asked.group(1)) != int(display.group(2)) - int(display.group(1))
    if frame:
        found["frame"] = [int(v) for v in frame.groups()]
    if frame and given:
        found["top"] = found["frame"][1] + int(given.group(2))
    if region:
        found["region"] = region.group(1).strip()
    return found


def pss(d):
    total = re.search(r"TOTAL(?: PSS:)?\s+(\d+)", d.shell(f"dumpsys meminfo {APP}", check=False))
    return total and int(total.group(1))


def screen(d):
    sizes = re.findall(r"(\d+)x(\d+)", d.shell("wm size"))
    return int(sizes[-1][0]), int(sizes[-1][1])


def turn(d, value):
    d.shell(f"settings put system accelerometer_rotation 0; settings put system user_rotation {value}")
    d.shell(f"wm set-user-rotation lock {value}", check=False)
    d.shell(f"wm user-rotation lock {value}", check=False)


def turned(day, rotation):
    state = day.session.state()
    landscape = state["width"] > state["height"]
    assert landscape == bool(rotation), f"the screen did not turn: {state['width']}x{state['height']}"


def menu_tap(day, label):
    day.session.toolbar("menu")
    for _ in range(4):
        if day.session.find(text=label) is not None:
            break
        x0, y0, x1, y1 = day.session.bounds("panel_container", refresh=True)
        x = (x0 + x1) // 2
        day.device.shell(f"input swipe {x} {y1 - 30} {x} {y0 + 30} 300")
        time.sleep(1)
    day.session.tap_text(label)


def keyboard_up(day):
    def probe():
        window = ime_window(day.device)
        return window.get("visible") and "top" in window and day.session.state() and window
    return driver.wait_for("keyboard window", probe, 120)


def show(day, page):
    day.session.start_page(page)
    keyboard_up(day)
    day.session.wait_ready()
    time.sleep(2)


def numbers(day, label):
    state = day.session.state()
    window = ime_window(day.device)
    tree = day.session.dump()
    bounds = {}
    for name in ("top_strip", "panel_container", "expanded_container", "keyboard_view"):
        node = day.session.find(driver.ID + name, tree=tree)
        if node is not None:
            bounds[name] = node.get("bounds")
    spoken = [w.get("bounds") for w in tree.iter("window") if w.get("type") == "2"]
    day.session.shot(label)
    if window.get("visible") and window.get("short"):
        day.records.append({"name": f"SHORT-{label}", "ok": False})
        print(f"SHORT {label}", flush=True)
    return measure(label, screen=screen(day.device), page_height=state["height"], ime=state["imeBottom"],
                   visible_bottom=state["visibleBottom"], editor_bottom=state["editorBottom"], window=window,
                   views=bounds, spoken=spoken, pss_kb=pss(day.device))


def not_covered(seen):
    top = seen["window"].get("top")
    assert top and seen["editor_bottom"] <= top, f"editor ends at {seen['editor_bottom']}, keyboard starts at {top}"
    return seen


def passes_touches(day, label):
    before = day.session.state()["taps"]
    top = ime_window(day.device)["top"]
    width = day.session.state()["width"]
    for up in (200, 400):
        day.session.tap_xy((width / 2, top - up))
        time.sleep(1)
    reached = day.session.state()["taps"] - before
    measure(label, keyboard_top=top, taps_reaching_the_page=reached)
    assert reached == 2, f"{reached} of 2 taps above the keyboard reached the page"
    return reached


def geometry(day):
    for page in PAGES:
        def one(page=page):
            day.use()
            show(day, page)
            seen = numbers(day, f"page-{page}")
            return seen if page == "web_page" else not_covered(seen)
        day.step(f"page-{page}", one)


def shapes(day):
    density = None
    for name, prefs, rotation in (("default", {}, 0), ("lowest", {"keyboard_height_percent": 0}, 0),
                                  ("highest", {"keyboard_height_percent": 60}, 0),
                                  ("one-hand", {"android.one_handed": "left"}, 0), ("landscape", {}, 1),
                                  ("nine", NINE, 0)):
        def one(name=name, prefs=prefs, rotation=rotation):
            day.use(prefs)
            turn(day.device, rotation)
            time.sleep(2)
            show(day, "multiline_bar")
            turn(day.device, rotation)
            time.sleep(3)
            keyboard_up(day)
            turned(day, rotation)
            numbers(day, f"shape-{name}")
            return passes_touches(day, f"touch-{name}")
        day.step(f"shape-{name}", one)
        turn(day.device, 0)


def split(day):
    def one():
        d = day.device
        day.use()
        show(day, "multiline_bar")
        d.shell("am start -a android.settings.SETTINGS", check=False)
        time.sleep(3)
        show(day, "multiline_bar")
        listed = d.shell("am stack list", check=False)
        ours = re.search(r"taskId=(\d+): " + re.escape(APP), listed)
        if not ours:
            raise AssertionError(f"no task for the test page: {listed[:400]}")
        d.shell("dumpsys activity service SystemUIService WMShell splitscreen moveToSideStage "
                f"{ours.group(1)} 1", check=False)
        time.sleep(5)
        state = day.session.state()
        if state["height"] > screen(d)[1] * 0.75:
            raise AssertionError("split screen did not start, not covered on this image")
        day.session.tap_xy((state["width"] / 2, state["editorBottom"] - 20))
        time.sleep(3)
        numbers(day, "split")
        return passes_touches(day, "touch-split")
    day.step("split", one)
    day.device.shell("input keyevent KEYCODE_HOME", check=False)


def inside_the_screen(day, label):
    seen = numbers(day, label)
    state = day.session.state()
    height = min(seen["screen"]) if state["width"] > state["height"] else max(seen["screen"])
    for name, bounds in seen["views"].items():
        bottom = int(re.findall(r"\d+", bounds)[-1])
        assert bottom <= height, f"{name} ends at {bottom}, the screen at {height}"
    return label


def panels(day):
    def fresh(prefs=None, rotation=0):
        day.use(prefs)
        turn(day.device, rotation)
        time.sleep(2)
        show(day, "multiline_bar")
        turn(day.device, rotation)
        time.sleep(3)
        keyboard_up(day)
        turned(day, rotation)

    for rotation, way in ((0, "portrait"), (1, "landscape")):
        for name in ("emoji", "symbols", "clipboard", "menu"):
            def one(name=name, rotation=rotation, way=way):
                fresh({}, rotation)
                if name == "symbols":
                    menu_tap(day, "符号")
                else:
                    day.session.toolbar(name)
                time.sleep(2)
                return inside_the_screen(day, f"panel-{name}-{way}")
            day.step(f"panel-{name}-{way}", one)
        for name, label, prefs in (("handwriting", "手写", {"android.handwriting_enabled": True}), ("voice", "语音", {})):
            def card(name=name, label=label, prefs=prefs, rotation=rotation, way=way):
                fresh(prefs, rotation)
                menu_tap(day, label)
                time.sleep(3)
                return inside_the_screen(day, f"panel-{name}-{way}")
            day.step(f"panel-{name}-{way}", card)

        def candidates(rotation=rotation, way=way):
            fresh({}, rotation)
            day.session.type_keys(list("shi"))
            day.session.candidate_button("expand")
            time.sleep(2)
            return inside_the_screen(day, f"expanded-{way}")
        day.step(f"expanded-{way}", candidates)

        def held(rotation=rotation, way=way):
            fresh({}, rotation)
            day.session.hold(keyboard.center(day.session.key_rect("q")), shot=f"popup-{way}")
            return f"popup-{way}"
        day.step(f"popup-{way}", held)

        def bubble(rotation=rotation, way=way):
            fresh({}, rotation)
            day.session.hold(keyboard.center(day.session.key_rect(",")), shot=f"bubble-{way}")
            return f"bubble-{way}"
        day.step(f"bubble-{way}", bubble)
        turn(day.device, 0)


def life(day):
    d = day.device

    def gone(label):
        time.sleep(3)
        state, window = day.session.state(), ime_window(d)
        measure(label, ime=state and state["imeBottom"], window=window)
        return state

    def back_and_tap(label):
        def one():
            day.use()
            show(day, "multiline_bar")
            first = day.session.state()["imeBottom"]
            d.shell("input keyevent KEYCODE_BACK")
            assert gone(label + "-hidden")["imeBottom"] == 0, "the page still sees a keyboard"
            state = day.session.state()
            day.session.tap_xy((state["width"] / 2, state["editorBottom"] - 20))
            keyboard_up(day)
            time.sleep(2)
            assert numbers(day, label)["ime"] == first, "the keyboard came back with another height"
            return first
        day.step(label, one)

    def switched():
        day.use()
        show(day, "multiline_bar")
        ours = d.shell("settings get secure default_input_method").strip()
        first = day.session.state()["imeBottom"]
        other = next(n for n in d.shell("ime list -a -s").split() if not n.startswith(APP + "/"))
        d.shell(f"ime enable {other}; ime set {other}")
        time.sleep(4)
        numbers(day, "other-keyboard")
        d.shell(f"ime set {ours}")
        time.sleep(4)
        keyboard_up(day)
        assert numbers(day, "switched-back")["ime"] == first
        return first

    def locked():
        day.use()
        show(day, "multiline_bar")
        first = day.session.state()["imeBottom"]
        d.shell("input keyevent KEYCODE_SLEEP")
        time.sleep(3)
        d.shell("input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard")
        time.sleep(4)
        state = day.session.state()
        day.session.tap_xy((state["width"] / 2, state["editorBottom"] - 20))
        keyboard_up(day)
        time.sleep(2)
        assert numbers(day, "after-lock")["ime"] == first
        return first

    def hardware():
        d.shell("settings put secure show_ime_with_hard_keyboard 0")
        day.use()
        day.session.soft_keyboard = False
        day.session.put_soft_keyboard(False)
        day.session.start_page("multiline_bar")
        time.sleep(6)
        d.shell("input text a")
        time.sleep(3)
        numbers(day, "hardware-keyboard")
        state, window = day.session.state(), ime_window(d)
        if window.get("visible") and "top" in window:
            assert state["editorBottom"] <= window["top"]
            passes_touches(day, "touch-hardware")
        day.session.put_soft_keyboard(True)
        return state["imeBottom"]

    scales = "window_animation_scale", "transition_animation_scale", "animator_duration_scale"
    d.shell("; ".join(f"settings put global {s} 1" for s in scales))
    back_and_tap("hide-and-show")
    day.step("switch-keyboard", switched)
    day.step("lock", locked)
    day.step("hardware-keyboard", hardware)
    d.shell("; ".join(f"settings put global {s} 0" for s in scales))


def timing(day):
    def cold():
        samples = []
        for _ in range(10):
            day.use()
            day.session.start_page("multiline_bar")
            samples += driver.wait_for("first show timed", lambda: (day.session.state() or {}).get("shownMs"), 120)[:1]
        return measure("first-show-ms", samples=samples, median=sorted(samples)[len(samples) // 2])

    def warm():
        day.use()
        show(day, "multiline_bar")
        for count in range(2, 12):
            day.device.shell("input keyevent KEYCODE_BACK")
            time.sleep(2)
            state = day.session.state()
            day.session.tap_xy((state["width"] / 2, state["editorBottom"] - 20))
            driver.wait_for("show timed", lambda: len(day.session.state()["shownMs"]) >= count, 60)
            time.sleep(1)
        samples = day.session.state()["shownMs"][1:]
        return measure("every-show-ms", samples=samples, median=sorted(samples)[len(samples) // 2])

    day.step("first-show", cold)
    day.step("every-show", warm)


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
    device.shell("logcat -G 16M")
    day = Day(device, out)
    for part in (geometry, shapes, split, panels, life, timing):
        try:
            part(day)
        except Exception as error:
            traceback.print_exc()
            day.records.append({"name": f"{part.__name__}-aborted", "ok": False, "error": repr(error)[:900]})
            turn(device, 0)
    log = device.adb("logcat", "-b", "all", "-d", check=False, timeout=300).decode(errors="replace")
    (out / "logcat.txt").write_text(log, "utf-8")
    crashed = [line for line in log.splitlines()
               if re.search(r"FATAL EXCEPTION|am_crash|am_anr|ANR in|Fatal signal", line) and "msime" in line.lower()]
    day.records.append({"name": "no-crash-no-anr", "ok": not crashed, "lines": crashed[:20]})
    day.save()
    failed = [r["name"] for r in day.records if not r["ok"]]
    print(f"SUMMARY window: {len(day.records) - len(failed)} ok, {len(failed)} bad: {failed}", flush=True)
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
