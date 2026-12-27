"""转屏之后键盘停稳的位置：同一朝向每次的键盘顶端和应用收到的高度都一样，输入框不被盖住。

只看停稳以后的读数。转屏瞬间系统会把上一朝向的高度给新窗口一两帧，系统键盘也一样，不算失败。
"""
import time

import driver
from device_probe import Skip, covered, moved

PAGE = "multiline_bar"
NAMES = {False: "upright", True: "sideways"}
FOCUS_MAY_BE_LOST_SDK = 35


def resting(probe, label, baseline, landscape):
    now = probe.settled(label)
    problems = covered(now) + moved(baseline.setdefault(landscape, now), now)
    if problems:
        probe.session.shot(label)
    probe.expect(label, problems)


def trips(probe, baseline):
    probe.fresh(page=PAGE)
    resting(probe, "start", baseline, False)
    for number in range(1, probe.rounds + 1):
        for landscape in (True, False):
            probe.turn(landscape)
            resting(probe, f"turn-{number:02d}-{NAMES[landscape]}", baseline, landscape)


def reopen_after_the_keyboard_died(probe):
    probe.fresh(landscape=True, page=PAGE)
    old = probe.session.ime_pid()
    assert old, "no keyboard process to kill"
    probe.device.shell(f"kill -9 {old} || run-as {driver.PACKAGE} kill -9 {old}", check=False)
    time.sleep(1)
    if set(old.split()) & set(probe.session.ime_pid().split()):
        raise Skip("this device lets neither the shell nor the app kill the keyboard process")
    probe.show(PAGE)
    state = probe.state()
    assert state["width"] > state["height"], "the screen did not stay sideways"
    return state["editorFocused"]


def first_shown_sideways(probe, baseline):
    """键盘进程刚结束、应用还活着时在横屏重新打开页面。

    应用要活过键盘进程，所以这一步用单独成进程的测试页。安卓 15 上输入框可能丢焦点，系统自带键盘同样会丢，
    丢了要靠再点一下，所以那里只记次数。
    """
    sdk = int(probe.device.shell("getprop ro.build.version.sdk").strip())
    probe.component = driver.PAGE_APART
    try:
        lost = 0
        for number in range(1, probe.rounds + 1):
            if not reopen_after_the_keyboard_died(probe):
                lost += 1
                probe.focus_editor()
                probe.keyboard_up()
            resting(probe, f"first-sideways-{number:02d}", baseline, True)
    finally:
        probe.component = driver.PAGE
    result = f"editor lost focus {lost} of {probe.rounds}"
    print(result, flush=True)
    if lost and sdk != FOCUS_MAY_BE_LOST_SDK:
        probe.expect("first-shown-sideways", [result])
    return result


def turned_while_hidden(probe, baseline):
    probe.fresh(page=PAGE)
    for number, landscape in enumerate((True, False, True, False), 1):
        probe.hide_keyboard()
        probe.turn(landscape, keyboard=False)
        probe.tap_editor()
        probe.keyboard_up()
        probe.session.wait_ready()
        resting(probe, f"hidden-turn-{number}-{NAMES[landscape]}", baseline, landscape)


def run(probe):
    baseline = {}
    probe.step("turns", lambda: trips(probe, baseline))
    probe.step("first-shown-sideways", lambda: first_shown_sideways(probe, baseline))
    probe.step("turned-while-hidden", lambda: turned_while_hidden(probe, baseline))
