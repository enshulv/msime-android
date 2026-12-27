"""键盘高度：不盖住输入框，键盘上方的点按到得了应用，面板不出屏幕，收起、切换、锁屏之后高度不变。

输入法窗口要和屏幕一样高。Android 10 上读不到键盘窗口，这一项跑不了。
"""
import re
import time

import driver
from device_probe import Skip, bounds_of, covered, moved

APP = driver.PACKAGE
PAGES = ("multiline_bar", "pan_bottom", "edge_bottom", "web_page")
SHAPES = (("default", {}, False), ("lowest", {"keyboard_height_percent": 0}, False),
          ("highest", {"keyboard_height_percent": 60}, False),
          ("one-hand", {"android.one_handed": "left"}, False), ("landscape", {}, True),
          ("nine", {"keyboard_type": 1}, False))
VIEWS = ("top_strip", "panel_container", "expanded_container", "keyboard_view")


def full_window(probe, label):
    window = probe.window()
    if window.get("visible") and window.get("short"):
        probe.expect(label, ["the input window asks for less than the screen"])


def seen(probe, label):
    full_window(probe, label)
    now = probe.settled(label)
    probe.session.shot(label)
    return now


def overlap(now):
    return max(0, now["editor_bottom"] - now["keyboard_top"])


def overlap_with_the_system_keyboard(probe, page):
    device = probe.device
    others = [name for name in device.shell("ime list -a -s").split() if not name.startswith(APP + "/")]
    if not others:
        raise Skip("no system keyboard to compare with")
    other = next((name for name in others if "latin" in name.lower()), others[0])
    device.shell(f"ime enable {other}; ime set {other}")
    try:
        probe.session.start_page(page)
        driver.wait_for("system keyboard", lambda: probe.window().get("top") and probe.state()["imeBottom"], 120)
        return other, overlap(probe.settled(f"page-{page}-system"))
    finally:
        device.shell(f"ime set {probe.session.ime}; ime disable {other}")


def panned_like_the_system_keyboard(probe, now):
    """整页上移只保证光标露出来，输入框下沿可能在键盘后面，所以和系统键盘比露出多少。"""
    ours = overlap(now)
    if not ours:
        return None
    other, theirs = overlap_with_the_system_keyboard(probe, "pan_bottom")
    result = f"{ours}px of the editor behind the keyboard, {theirs}px behind {other}"
    if ours > theirs:
        probe.expect("pan_bottom", [result])
    return result


def pages(probe):
    for page in PAGES:
        def one(page=page):
            probe.fresh(page=page)
            now = seen(probe, f"page-{page}")
            if page == "pan_bottom":
                return panned_like_the_system_keyboard(probe, now)
            if page != "web_page":
                probe.expect(page, covered(now))
        probe.step(f"page-{page}", one)


def shapes(probe):
    for name, prefs, landscape in SHAPES:
        def one(name=name, prefs=prefs, landscape=landscape):
            probe.fresh(prefs, landscape=landscape)
            probe.expect(name, covered(seen(probe, f"shape-{name}")))
            probe.expect(name, probe.taps_pass())
        probe.step(f"shape-{name}", one)


def split_screen(probe):
    def one():
        device = probe.device
        probe.fresh()
        device.shell("am start -a android.settings.SETTINGS", check=False)
        time.sleep(3)
        probe.show("multiline_bar")
        listed = device.shell("am stack list", check=False)
        ours = re.search(r"taskId=(\d+): " + re.escape(APP), listed)
        if not ours:
            raise Skip("this image lists no task to move into split screen")
        full = probe.state()["height"]
        device.shell("dumpsys activity service SystemUIService WMShell splitscreen moveToSideStage "
                     f"{ours.group(1)} 1", check=False)
        time.sleep(5)
        if probe.state()["height"] > full * 0.75:
            raise Skip("split screen did not start on this image")
        probe.tap_editor()
        time.sleep(3)
        now = seen(probe, "split")
        if probe.session.find(text="multiline_bar") is None or probe.state()["height"] > full * 0.75:
            raise Skip("the test page did not stay in split screen on this image")
        probe.expect("split", covered(now))
        probe.expect("split", probe.taps_pass())
    probe.step("split-screen", one)
    probe.device.shell("input keyevent KEYCODE_HOME", check=False)


def inside_the_screen(probe, label):
    seen(probe, label)
    height = probe.window()["frame"][3]
    tree = probe.session.dump()
    for name in VIEWS:
        node = probe.session.find(driver.ID + name, tree=tree)
        if node is not None and bounds_of(node)[3] > height:
            probe.expect(label, [f"{name} ends at {bounds_of(node)[3]}, the screen at {height}"])


def panels(probe):
    for landscape, way in ((False, "portrait"), (True, "landscape")):
        for name, open_it in (("emoji", lambda s: s.toolbar("emoji")), ("clipboard", lambda s: s.toolbar("clipboard")),
                              ("menu", lambda s: s.toolbar("menu")), ("symbols", lambda s: s.menu_item("符号"))):
            def one(name=name, open_it=open_it, landscape=landscape, way=way):
                probe.fresh(landscape=landscape)
                open_it(probe.session)
                driver.wait_for("panel", lambda: probe.node("panel_container"))
                inside_the_screen(probe, f"panel-{name}-{way}")
            probe.step(f"panel-{name}-{way}", one)

        def candidates(landscape=landscape, way=way):
            probe.fresh(landscape=landscape)
            probe.session.type_keys(["s", "h", "i"])
            probe.session.candidate_button("expand")
            driver.wait_for("candidate grid", lambda: probe.node("expanded_container"))
            inside_the_screen(probe, f"expanded-{way}")
        probe.step(f"panel-candidates-{way}", candidates)


def hide_and_show(probe):
    probe.fresh()
    before = probe.settled("shown")
    probe.hide_keyboard()
    probe.tap_editor()
    probe.keyboard_up()
    probe.expect("hide-and-show", moved(before, seen(probe, "shown-again")))


def switch_to_the_system_keyboard(probe):
    device = probe.device
    ours = driver.default_keyboard(device)
    others = [name for name in device.shell("ime list -a -s").split() if not name.startswith(APP + "/")]
    if not others:
        raise Skip("no other keyboard to switch to")
    device.shell(f"ime enable {others[0]}; ime set {others[0]}")
    return ours, others[0]


def switch_back(probe, ours, other):
    probe.device.shell(f"ime set {ours}; ime disable {other}")
    time.sleep(4)


def shown(probe):
    window = probe.window()
    return window.get("visible") and "top" in window and probe.state()["imeBottom"]


def switch_keyboard(probe):
    probe.fresh()
    before = probe.settled("ours")
    ours, other = switch_to_the_system_keyboard(probe)
    driver.wait_for("the system keyboard on screen", lambda: shown(probe), 60)
    time.sleep(2)
    switch_back(probe, ours, other)
    probe.keyboard_up()
    probe.expect("switch-keyboard", moved(before, seen(probe, "switched-back")))


def switch_keyboard_at_once(probe):
    """系统键盘还没露面就切回时，应用可能撤掉要键盘的请求，键盘要点一下输入框才出来。只记次数；点了还不出来算失败。"""
    probe.fresh()
    before = probe.settled("ours")
    needed_a_tap = 0
    for number in range(1, probe.rounds + 1):
        ours, other = switch_to_the_system_keyboard(probe)
        switch_back(probe, ours, other)
        if not shown(probe):
            needed_a_tap += 1
            probe.tap_editor()
            driver.wait_for("the keyboard after tapping the field", lambda: shown(probe), 30)
        probe.expect("switch-keyboard-at-once", moved(before, seen(probe, f"switched-back-at-once-{number:02d}")))
    result = f"needed a tap on the field {needed_a_tap} of {probe.rounds}"
    print(result, flush=True)
    return result


def lock_screen(probe):
    probe.fresh()
    before = probe.settled("before-lock")
    probe.device.shell("input keyevent KEYCODE_SLEEP")
    time.sleep(3)
    probe.device.shell("input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard")
    time.sleep(4)
    probe.tap_editor()
    probe.keyboard_up()
    probe.expect("lock", moved(before, seen(probe, "after-lock")))


def hardware_keyboard(probe):
    probe.rotate_screen(False)
    probe.use()
    probe.session.put_soft_keyboard(False)
    try:
        probe.session.start_page("multiline_bar")
        time.sleep(6)
        probe.device.shell("input text a")
        time.sleep(3)
        window = probe.window()
        full_window(probe, "hardware-keyboard")
        probe.session.shot("hardware-keyboard")
        if window.get("visible") and "top" in window:
            probe.expect("hardware-keyboard", covered(probe.settled("hardware-keyboard")))
            probe.expect("hardware-keyboard", probe.taps_pass())
    finally:
        probe.session.put_soft_keyboard(True)


def life(probe):
    device = probe.device
    scales = "window_animation_scale", "transition_animation_scale", "animator_duration_scale"
    device.shell("; ".join(f"settings put global {scale} 1" for scale in scales))
    try:
        for name, action in (("hide-and-show", hide_and_show), ("switch-keyboard", switch_keyboard),
                             ("switch-keyboard-at-once", switch_keyboard_at_once),
                             ("lock", lock_screen), ("hardware-keyboard", hardware_keyboard)):
            probe.step(name, lambda action=action: action(probe))
    finally:
        device.shell("; ".join(f"settings put global {scale} 0" for scale in scales))


def run(probe):
    pages(probe)
    shapes(probe)
    split_screen(probe)
    panels(probe)
    life(probe)
