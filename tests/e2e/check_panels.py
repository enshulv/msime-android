"""横屏下的面板：高度和打字时的键区一致，键盘顶端、应用收到的高度不变，键盘上方的点按到得了应用。

表情面板五个页签、功能菜单、展开候选、手写面板的排版，以及开着面板转屏。手写只查布局，不查识别。
"""
import time
import traceback

import driver
from device_probe import bounds_of, covered, moved

TABS = ("表情", "颜文字", "符号", "最近使用", "剪贴板")
CLIP = "剪贴板里的一条"
EFFECT_WAIT = 3.0
ITEM_ROUNDS = 20
BASE = {"utility.clipboard_history": True}
NINE = dict(BASE, keyboard_type=1)
ONE_HAND = dict(BASE, **{"android.one_handed": "right"})
LOW_KEYBOARD = dict(BASE, keyboard_height_percent=30)
HANDWRITING = dict(BASE, **{"android.handwriting_enabled": True})
LOWEST_DP = 174
PAGING_DP, KEYS_DP = 56, 64


def typing_screen(probe, prefs):
    probe.fresh(prefs, landscape=True)
    probe.focus_editor()
    keys = probe.box("keyboard_view")
    return dict(probe.settled("typing"), keys=keys)


def checked(probe, label, typing, view="panel_container"):
    now = probe.settled(label)
    panel = probe.node(view)
    probe.session.shot(label)
    probe.measure(label, panel=panel, typing_keys=typing["keys"])
    if not panel:
        probe.expect(label, ["the panel is not open"])
        return
    if (panel[1], panel[3]) != (typing["keys"][1], typing["keys"][3]):
        probe.expect(label, [f"panel spans {panel[1]}..{panel[3]}, "
                             f"the key area {typing['keys'][1]}..{typing['keys'][3]}"])
    probe.expect(label, moved(typing, now))
    probe.expect(label, probe.taps_pass())


def keys_back(probe, typing, label):
    driver.wait_for("keyboard again", lambda: probe.node("keyboard_view") and not probe.node("panel_container"))
    probe.session.shot(f"{label}-back")
    if probe.node("keyboard_view") != typing["keys"]:
        probe.expect(label, ["the keyboard came back somewhere else"])


def open_panel(probe):
    probe.session.toolbar("emoji")
    driver.wait_for("panel", lambda: probe.node("panel_container"))
    time.sleep(1)


def open_menu(probe):
    probe.session.toolbar("menu")
    driver.wait_for("menu", lambda: probe.node("panel_container"))
    time.sleep(1)


def first_item(probe):
    def target():
        if probe.texts(CLIP):
            return probe.texts(CLIP)[0]
        panel = probe.session.find(driver.ID + "panel_container")
        if panel is None:
            return None
        grids = [n for n in panel.iter("node") if n.get("class") == "android.view.View" and len(n) == 0]
        if not grids:
            return None
        x0, y0, x1, y1 = bounds_of(grids[-1])
        side = int(20 * probe.state()["density"])
        return [x0, y0, x0 + 2 * side, y0 + 2 * side] if x1 > x0 and y1 > y0 else None
    return driver.wait_for("an item in the panel", target)


def text_of(probe):
    return probe.state()["text"]


def one_tab(probe, tab, typing, label):
    probe.press(tab)
    checked(probe, f"{label}-{tab}", typing)
    before = text_of(probe)
    probe.tap_box(first_item(probe))
    item = text_of(probe)
    if len(item) <= len(before):
        probe.expect(label, [f"tapping an item on {tab} typed nothing: {before!r} -> {item!r}"])
    if tab == "剪贴板":
        open_panel(probe)
        probe.press(tab)
    probe.press("删除")
    deleted = text_of(probe)
    if len(deleted) >= len(item):
        probe.expect(label, [f"delete on {tab} did nothing: {item!r} -> {deleted!r}"])
    probe.press("空格")
    spaced = text_of(probe)
    if spaced != deleted + " ":
        probe.expect(label, [f"space on {tab}: {deleted!r} -> {spaced!r}"])
    probe.press("回车")
    entered = text_of(probe)
    if entered != spaced + "\n":
        probe.expect(label, [f"enter on {tab}: {spaced!r} -> {entered!r}"])
    checked(probe, f"{label}-{tab}-used", typing)


def tabs(probe, name, prefs, wanted):
    def one():
        typing = typing_screen(probe, prefs)
        probe.session.copy([CLIP])
        open_panel(probe)
        for tab in wanted:
            try:
                one_tab(probe, tab, typing, name)
            except Exception as error:
                traceback.print_exc()
                probe.session.shot(f"failed-{name}-{tab}")
                probe.expect(name, [f"{tab}: {error}"])
                if not probe.node("panel_container"):
                    open_panel(probe)
        probe.press("ABC")
        keys_back(probe, typing, name)
    probe.step(name, one)


def tap_and_wait(probe, key, expected):
    box = max(driver.wait_for(f"key {key} in the panel", lambda: probe.texts(key) or None), key=lambda b: b[0])
    start = probe.state()
    probe.session.tap_xy(((box[0] + box[2]) / 2, (box[1] + box[3]) / 2))
    began = time.monotonic()
    state = probe.state()
    while state["text"] != expected and time.monotonic() - began < EFFECT_WAIT:
        time.sleep(0.05)
        state = probe.state()
    if state["text"] == expected:
        return []
    return [f"{key} did not arrive: {start['text'][-6:]!r} -> {state['text'][-6:]!r}, "
            f"keys the app received {state['keyDowns'][len(start['keyDowns']):]}, "
            f"editor focused {start['editorFocused']} -> {state['editorFocused']}"]


def open_handwriting(probe):
    probe.session.menu_item("手写")
    driver.wait_for("handwriting", lambda: probe.texts("清空") or None)
    time.sleep(1)


def handwriting(probe):
    def one():
        typing = typing_screen(probe, HANDWRITING)
        open_handwriting(probe)
        checked(probe, "handwriting", typing)
        before = text_of(probe)
        probe.press("空格")
        spaced = text_of(probe)
        if spaced != before + " ":
            probe.expect("handwriting", [f"space: {before!r} -> {spaced!r}"])
        probe.press("回车")
        entered = text_of(probe)
        if entered != spaced + "\n":
            probe.expect("handwriting", [f"enter: {spaced!r} -> {entered!r}"])
        probe.press("退格")
        deleted = text_of(probe)
        if len(deleted) >= len(entered):
            probe.expect("handwriting", [f"delete did nothing: {entered!r} -> {deleted!r}"])
        checked(probe, "handwriting-used", typing)
        probe.press("键盘")
        keys_back(probe, typing, "handwriting")
    probe.step("handwriting", one)


def every_tap(probe, name, prefs, open_it):
    def one():
        typing_screen(probe, prefs)
        open_it(probe)
        for index in range(ITEM_ROUNDS):
            before = text_of(probe)
            for key, expected in (("空格", before + " "), ("回车", before + " \n")):
                probe.expect(f"round {index}", tap_and_wait(probe, key, expected))
    probe.step(name, one)


def menu(probe):
    def plain():
        typing = typing_screen(probe, BASE)
        open_menu(probe)
        checked(probe, "menu", typing)
        probe.press("收起")
        keys_back(probe, typing, "menu")

    def low():
        typing = typing_screen(probe, LOW_KEYBOARD)
        open_menu(probe)
        panel, now = probe.box("panel_container"), probe.settled("menu-low")
        probe.session.shot("menu-low")
        lowest = round(LOWEST_DP * probe.state()["density"])
        wanted = max(lowest, typing["keys"][3] - typing["keys"][1])
        if panel[3] - panel[1] != wanted:
            probe.expect("menu-low", [f"panel is {panel[3] - panel[1]}px high, wanted {wanted}px"])
        probe.expect("menu-low", covered(now))

    probe.step("menu", plain)
    probe.step("menu-low", low)


def grid_tap(probe, column_dp, share):
    x0, y0, x1, y1 = probe.box("expanded_container")
    density = probe.state()["density"]
    x = x0 + column_dp * density if column_dp >= 0 else x1 + column_dp * density
    probe.session.tap_xy((x, y0 + (y1 - y0) * share))
    time.sleep(1.2)


def expand(probe):
    probe.session.candidate_button("expand")
    driver.wait_for("candidate grid", lambda: probe.node("expanded_container"))
    time.sleep(1)


def delete_and_pick(probe):
    typed = text_of(probe)
    grid_tap(probe, -KEYS_DP / 2, 3 / 8)
    probe.session.shot("grid-deleted")
    deleted = text_of(probe)
    if len(deleted) >= len(typed):
        probe.expect("grid-delete", [f"delete did nothing: {typed!r} -> {deleted!r}"])
    grid_tap(probe, PAGING_DP + 30, 1 / 8)
    picked = probe.session.result()
    probe.session.shot("grid-picked")
    if picked["preedit"] or not picked["committed"]:
        probe.expect("grid-pick", [f"tapping the first candidate committed nothing: {picked['text']!r}, "
                                   f"still composing {picked['preedit']!r}"])


def candidate_grid(probe):
    def one():
        typing = typing_screen(probe, BASE)
        probe.session.type_keys(["s", "h", "i"])
        time.sleep(1)
        composing = probe.settled("composing")["app_keyboard_height"]
        expand(probe)
        checked(probe, "grid", dict(typing, app_keyboard_height=composing), "expanded_container")
        grid_tap(probe, -KEYS_DP / 2, 1 / 8)
        if probe.node("expanded_container"):
            probe.expect("grid-close", ["the collapse key did nothing"])
        expand(probe)
        delete_and_pick(probe)
    probe.step("candidate-grid", one)


def turn_with_panel_open(probe):
    def one():
        typing = typing_screen(probe, BASE)
        open_panel(probe)
        checked(probe, "turn-before", typing)
        probe.turn(False)
        upright = probe.settled("turn-upright")
        probe.session.shot("turn-upright")
        probe.expect("turn-upright", covered(upright))
        probe.turn(True)
        time.sleep(2)
        if probe.node("panel_container"):
            checked(probe, "turn-back", typing)
            probe.press("ABC")
        keys_back(probe, typing, "turn")
    probe.step("turn-with-panel-open", one)


def run(probe):
    tabs(probe, "tabs", BASE, TABS)
    tabs(probe, "tabs-nine", NINE, ("表情", "符号"))
    tabs(probe, "tabs-one-hand", ONE_HAND, TABS)
    turn_with_panel_open(probe)
    menu(probe)
    candidate_grid(probe)
    every_tap(probe, "every-tap-arrives", BASE, open_panel)
    handwriting(probe)
    every_tap(probe, "handwriting-every-tap-arrives", HANDWRITING, open_handwriting)
