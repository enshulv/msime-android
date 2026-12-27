#!/usr/bin/env python3
"""横屏下表情面板五个页签、功能菜单、展开候选与手写面板的设备验收。每步记数字和截图，数字以 `M ` 开头打到日志。

    bash tests/e2e/emulator.sh python3 tests/e2e/personas/land_panels.py --apk app-debug.apk --out results

手动工具。
"""
import argparse
import os
import re
import sys
import time
import traceback
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
sys.path.insert(0, str(Path(__file__).resolve().parent))

import driver  # noqa: E402
from day import Day, turn  # noqa: E402
from window import ime_window, keyboard_up, measure, show  # noqa: E402

TABS = ("表情", "颜文字", "符号", "最近使用", "剪贴板")
CLIP = "剪贴板里的一条"
TAP_HEIGHTS = (34, 44)
ROUNDS = 20
EFFECT_WAIT = 3.0
PROBLEMS = []
BASE = {"utility.clipboard_history": True}
NINE = dict(BASE, keyboard_type=1)
ONE_HAND = dict(BASE, **{"android.one_handed": "right"})
HANDWRITING = dict(BASE, **{"android.handwriting_enabled": True})
LOW_KEYBOARD = dict(BASE, keyboard_height_percent=30)
LOWEST_DP = 174
PAGING_DP, KEYS_DP = 56, 64


def box(day, name, tree=None):
    node = day.session.find(driver.ID + name, tree=tree)
    return node is not None and [int(v) for v in re.findall(r"-?\d+", node.get("bounds"))]


def nodes_named(day, text):
    tree = day.session.dump()
    found = []
    for node in tree.iter("node"):
        if node.get("package") == driver.PACKAGE and node.get("text") == text:
            found.append([int(v) for v in re.findall(r"-?\d+", node.get("bounds"))])
    return found


def tap_box(day, bounds):
    day.session.tap_xy(((bounds[0] + bounds[2]) / 2, (bounds[1] + bounds[3]) / 2))
    time.sleep(1.2)


def press(day, text):
    found = driver.wait_for(f"view with text {text}", lambda: nodes_named(day, text))
    tap_box(day, max(found, key=lambda b: b[0]))


def text_of(day):
    return day.session.state()["text"]


def typing_screen(day):
    day.session.wait_ready()
    time.sleep(1)
    focus_editor(day)
    state, window = day.session.state(), ime_window(day.device)
    keys = box(day, "keyboard_view")
    assert keys, "no key area while typing"
    measure("typing", keys=keys, ime=state["imeBottom"], editor_bottom=state["editorBottom"],
            keyboard_top=window["top"], covered_while_typing=state["editorBottom"] > window["top"])
    return {"keys": keys, "ime": state["imeBottom"], "top": window["top"], "editor": state["editorBottom"],
            "text": state["text"]}


def focus_editor(day):
    state = day.session.state()
    measure("focus", editor_focused=state["editorFocused"], editor_bottom=state["editorBottom"])
    if state["editorFocused"]:
        return
    day.session.tap_xy((state["width"] / 2, state["editorBottom"] - 10 * day.session.density()))
    driver.wait_for("editor focus", lambda: day.session.state()["editorFocused"])
    time.sleep(1)


def expect(label, held, what):
    if not held:
        PROBLEMS.append(f"{label}: {what}")
        print(f"BROKEN {label}: {what}", flush=True)


def checked(day, label, typing, view="panel_container"):
    state, window = day.session.state(), ime_window(day.device)
    panel = box(day, view)
    day.session.shot(label)
    measure(label, panel=panel, typing_keys=typing["keys"], ime=state["imeBottom"], typing_ime=typing["ime"],
            editor_bottom=state["editorBottom"], keyboard_top=window.get("top"))
    if not panel:
        expect(label, False, "the panel is not open")
        return
    expect(label, (panel[1], panel[3]) == (typing["keys"][1], typing["keys"][3]),
           f"panel spans {panel[1]}..{panel[3]}, the key area {typing['keys'][1]}..{typing['keys'][3]}")
    expect(label, window["top"] == typing["top"], f"keyboard at {window['top']}, while typing {typing['top']}")
    if state["text"] == typing["text"]:
        expect(label, state["editorBottom"] == typing["editor"],
               f"editor ends at {state['editorBottom']}, while typing with the same text {typing['editor']}")
    expect(label, state["imeBottom"] == typing["ime"], f"app got {state['imeBottom']}, while typing {typing['ime']}")
    before = state["taps"]
    for up in TAP_HEIGHTS:
        day.session.tap_xy((state["width"] / 2, up * day.session.density()))
        time.sleep(0.8)
    reached = day.session.state()["taps"] - before
    expect(label, reached == len(TAP_HEIGHTS), f"{reached} of {len(TAP_HEIGHTS)} taps above the keyboard reached")


def open_panel(day):
    day.session.toolbar("emoji")
    driver.wait_for("panel", lambda: box(day, "panel_container"))
    time.sleep(1)


def first_item(day):
    def target():
        if nodes_named(day, CLIP):
            return nodes_named(day, CLIP)[0]
        panel = day.session.find(driver.ID + "panel_container")
        grids = [n for n in panel.iter("node") if n.get("class") == "android.view.View" and len(n) == 0]
        if not grids:
            return None
        x0, y0, x1, y1 = [int(v) for v in re.findall(r"-?\d+", grids[-1].get("bounds"))]
        side = int(20 * day.session.density())
        return [x0, y0, x0 + 2 * side, y0 + 2 * side] if x1 > x0 and y1 > y0 else None
    return driver.wait_for("an item in the panel", target)


def one_tab(day, tab, typing, label):
    press(day, tab)
    checked(day, f"{label}-{tab}", typing)
    before = text_of(day)
    tap_box(day, first_item(day))
    item = text_of(day)
    expect(label, len(item) > len(before), f"tapping an item on {tab} typed nothing: {before!r} -> {item!r}")
    if tab == "剪贴板":
        day.session.shot(f"{label}-{tab}-picked")
        open_panel(day)
        press(day, tab)
    press(day, "删除")
    deleted = text_of(day)
    expect(label, len(deleted) < len(item), f"delete on {tab} did nothing: {item!r} -> {deleted!r}")
    press(day, "空格")
    spaced = text_of(day)
    expect(label, spaced == deleted + " ", f"space on {tab}: {deleted!r} -> {spaced!r}")
    press(day, "回车")
    entered = text_of(day)
    expect(label, entered == spaced + "\n", f"enter on {tab}: {spaced!r} -> {entered!r}")
    checked(day, f"{label}-{tab}-used", typing)


def back_to_keys(day, typing, label):
    press(day, "ABC")
    driver.wait_for("keyboard again", lambda: box(day, "keyboard_view") and not box(day, "panel_container"))
    day.session.shot(f"{label}-back")
    expect(label, box(day, "keyboard_view") == typing["keys"], "the keyboard came back somewhere else")


def closed_menu(day, typing, label):
    press(day, "收起")
    driver.wait_for("keyboard again", lambda: box(day, "keyboard_view") and not box(day, "panel_container"))
    expect(label, box(day, "keyboard_view") == typing["keys"], "the keyboard came back somewhere else")


def menu(day):
    def one():
        PROBLEMS.clear()
        typing = fresh(day, BASE)
        day.session.toolbar("menu")
        driver.wait_for("menu", lambda: box(day, "panel_container"))
        time.sleep(1)
        checked(day, "menu", typing)
        closed_menu(day, typing, "menu")
        return settle_up("menu")
    day.step("menu", one)


def low_menu(day):
    def one():
        PROBLEMS.clear()
        typing = fresh(day, LOW_KEYBOARD)
        day.session.toolbar("menu")
        driver.wait_for("menu", lambda: box(day, "panel_container"))
        time.sleep(1)
        panel, state, window = box(day, "panel_container"), day.session.state(), ime_window(day.device)
        day.session.shot("menu-low")
        measure("menu-low", panel=panel, typing_keys=typing["keys"], ime=state["imeBottom"],
                editor_bottom=state["editorBottom"], keyboard_top=window.get("top"))
        lowest = round(LOWEST_DP * day.session.density())
        expect("menu-low", panel[3] - panel[1] == max(lowest, typing["keys"][3] - typing["keys"][1]),
               f"panel is {panel[3] - panel[1]}px high")
        expect("menu-low", state["editorBottom"] <= window["top"], "the editor is covered")
        return settle_up("menu-low")
    day.step("menu-low", one)


def grid_tap(day, column_dp, share):
    x0, y0, x1, y1 = box(day, "expanded_container")
    x = x0 + column_dp * day.session.density() if column_dp >= 0 else x1 + column_dp * day.session.density()
    day.session.tap_xy((x, y0 + (y1 - y0) * share))
    time.sleep(1.2)


def open_grid(day):
    day.session.type_keys(["s", "h", "i"])
    time.sleep(1)
    composing = day.session.state()["imeBottom"]
    day.session.candidate_button("expand")
    driver.wait_for("candidate grid", lambda: box(day, "expanded_container"))
    time.sleep(1)
    return composing


def candidates(day):
    def one():
        PROBLEMS.clear()
        typing = fresh(day, BASE)
        composing = open_grid(day)
        checked(day, "grid", dict(typing, ime=composing), "expanded_container")
        before = text_of(day)
        grid_tap(day, -KEYS_DP / 2, 1 / 8)
        expect("grid-close", not box(day, "expanded_container"), "the collapse key did nothing")
        day.session.candidate_button("expand")
        driver.wait_for("candidate grid", lambda: box(day, "expanded_container"))
        grid_tap(day, -KEYS_DP / 2, 3 / 8)
        day.session.shot("grid-deleted")
        measure("grid-deleted", before=before, after=text_of(day))
        grid_tap(day, PAGING_DP + 30, 1 / 8)
        picked = text_of(day)
        expect("grid-pick", picked != before, f"tapping the first candidate changed nothing: {picked!r}")
        day.session.shot("grid-picked")
        return settle_up("grid")
    day.step("candidate-grid", one)


def handwriting(day):
    def one():
        PROBLEMS.clear()
        typing = fresh(day, HANDWRITING)
        day.session.menu_item("手写")
        driver.wait_for("handwriting", lambda: nodes_named(day, "清空"))
        time.sleep(1)
        checked(day, "handwriting", typing)
        before = text_of(day)
        press(day, "空格")
        spaced = text_of(day)
        expect("handwriting", spaced == before + " ", f"space: {before!r} -> {spaced!r}")
        press(day, "回车")
        entered = text_of(day)
        expect("handwriting", entered == spaced + "\n", f"enter: {spaced!r} -> {entered!r}")
        press(day, "退格")
        deleted = text_of(day)
        expect("handwriting", len(deleted) < len(entered), f"delete did nothing: {entered!r} -> {deleted!r}")
        checked(day, "handwriting-used", typing)
        press(day, "键盘")
        driver.wait_for("keyboard again", lambda: box(day, "keyboard_view") and not box(day, "panel_container"))
        expect("handwriting-back", box(day, "keyboard_view") == typing["keys"], "the keyboard came back somewhere else")
        return settle_up("handwriting")
    day.step("handwriting", one)


def tap_and_wait(day, key, expected):
    bounds = max(nodes_named(day, key), key=lambda b: b[0])
    point = ((bounds[0] + bounds[2]) / 2, (bounds[1] + bounds[3]) / 2)
    start = day.session.state()
    day.session.tap_xy(point)
    began = time.monotonic()
    state = day.session.state()
    while state["text"] != expected and time.monotonic() - began < EFFECT_WAIT:
        time.sleep(0.05)
        state = day.session.state()
    return {"key": key, "point": point, "before": start["text"][-6:], "after": state["text"][-6:],
            "worked": state["text"] == expected, "waited_ms": round((time.monotonic() - began) * 1000),
            "keys_received": state["keyDowns"][len(start["keyDowns"]):],
            "focused_before": start["editorFocused"], "focused_after": state["editorFocused"]}


def rounds(day, name, prefs, opened):
    def one():
        PROBLEMS.clear()
        fresh(day, prefs)
        opened(day)
        for index in range(ROUNDS):
            before = text_of(day)
            for key, expected in (("空格", before + " "), ("回车", before + " \n")):
                seen = tap_and_wait(day, key, expected)
                measure(f"{name}-{index}", **seen)
                expect(name, seen["worked"], f"round {index} {key}: {seen}")
        return settle_up(name)
    day.step(name, one)


def open_handwriting(day):
    day.session.menu_item("手写")
    driver.wait_for("handwriting", lambda: nodes_named(day, "清空"))
    time.sleep(1)


def fresh(day, prefs):
    day.use(prefs)
    show(day, "multiline_bar")
    turn(day, True)
    time.sleep(2)
    keyboard_up(day)
    return typing_screen(day)


def settle_up(name):
    problems, PROBLEMS[:] = list(PROBLEMS), []
    assert not problems, "; ".join(problems)
    return name


def tabs(day, name, prefs, wanted):
    def one():
        PROBLEMS.clear()
        typing = fresh(day, prefs)
        day.session.copy([CLIP])
        open_panel(day)
        for tab in wanted:
            try:
                one_tab(day, tab, typing, name)
            except Exception as error:
                traceback.print_exc()
                day.session.shot(f"failed-{name}-{tab}")
                expect(name, False, f"{tab}: {error}")
                if not box(day, "panel_container"):
                    open_panel(day)
        back_to_keys(day, typing, name)
        return settle_up(name)
    day.step(name, one)


def rotation(day):
    def one():
        PROBLEMS.clear()
        typing = fresh(day, BASE)
        open_panel(day)
        checked(day, "turn-before", typing)
        turn(day, False)
        time.sleep(3)
        state, window = day.session.state(), ime_window(day.device)
        panel = box(day, "panel_container")
        day.session.shot("turn-upright")
        measure("turn-upright", panel=panel, keys=box(day, "keyboard_view"), ime=state["imeBottom"],
                editor_bottom=state["editorBottom"], keyboard_top=window.get("top"))
        expect("turn-upright", state["editorBottom"] <= window["top"], "the editor is covered")
        turn(day, True)
        time.sleep(3)
        if box(day, "panel_container"):
            checked(day, "turn-back", typing)
            back_to_keys(day, typing, "turn")
        else:
            day.session.shot("turn-back")
            expect("turn-back", box(day, "keyboard_view") == typing["keys"],
                   "neither panel nor the same keyboard after turning back")
        settle_up("turn")
        return {"panel_open_upright": bool(panel)}
    day.step("turn-with-panel-open", one)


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
    tabs(day, "full", BASE, TABS)
    tabs(day, "nine", NINE, ("表情", "符号"))
    tabs(day, "one-hand", ONE_HAND, TABS)
    rotation(day)
    menu(day)
    low_menu(day)
    candidates(day)
    handwriting(day)
    rounds(day, "handwriting-rounds", HANDWRITING, open_handwriting)
    rounds(day, "emoji-rounds", BASE, open_panel)
    log = device.adb("logcat", "-b", "all", "-d", check=False, timeout=300).decode(errors="replace")
    (out / "logcat.txt").write_text(log, "utf-8")
    crashed = [line for line in log.splitlines()
               if re.search(r"FATAL EXCEPTION|am_crash|am_anr|ANR in|Fatal signal", line) and "msime" in line.lower()]
    day.records.append({"name": "no-crash-no-anr", "ok": not crashed, "lines": crashed[:20]})
    day.save()
    failed = [r["name"] for r in day.records if not r["ok"]]
    print(f"SUMMARY land-panels: {len(day.records) - len(failed)} ok, {len(failed)} bad: {failed}", flush=True)
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
