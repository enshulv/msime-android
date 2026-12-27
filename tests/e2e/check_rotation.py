"""转屏之后键盘停稳的位置：同一朝向每次的键盘顶端和应用收到的高度都一样，输入框不被盖住。

只看停稳以后的读数。转屏瞬间系统会把上一朝向的高度给新窗口一两帧，系统键盘也一样，不算失败。
"""
import driver
from device_probe import covered, moved

PAGE = "multiline_bar"
NAMES = {False: "upright", True: "sideways"}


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


def first_shown_sideways(probe, baseline):
    """键盘进程刚被结束，在横屏下重新打开页面。"""
    probe.fresh(landscape=True, page=PAGE)
    old = probe.session.ime_pid()
    assert old, "no keyboard process to kill"
    probe.device.run_as(f"kill -9 {old}", check=False)
    driver.wait_for("old keyboard process gone", lambda: old not in probe.session.ime_pid().split())
    probe.show(PAGE)
    resting(probe, "first-shown-sideways", baseline, True)


def turned_while_hidden(probe, baseline):
    probe.fresh(page=PAGE)
    for number, landscape in enumerate((True, False, True, False), 1):
        probe.device.shell("input keyevent KEYCODE_BACK")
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
