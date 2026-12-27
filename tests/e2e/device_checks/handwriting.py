"""手写实机检查：按用户的路开启手写、从应用里下载模型、写字、上屏、退格、清空、回键盘，断网再写一次。"""
import argparse
import time

import common
from common import ME, driver

MODEL = "handwriting-zh_CN"
TITLE = "简体中文手写模型"
# 笔画按 0..1 的方格给点
STROKES = {
    "一": [[(0.08, 0.52), (0.35, 0.50), (0.65, 0.49), (0.92, 0.48)]],
    "人": [[(0.52, 0.08), (0.50, 0.28), (0.42, 0.55), (0.27, 0.76), (0.08, 0.92)],
          [(0.49, 0.34), (0.58, 0.55), (0.72, 0.76), (0.93, 0.90)]],
    "中": [[(0.18, 0.25), (0.20, 0.45), (0.22, 0.65)],
          [(0.18, 0.25), (0.50, 0.24), (0.82, 0.23), (0.80, 0.45), (0.78, 0.65)],
          [(0.22, 0.63), (0.50, 0.62), (0.78, 0.61)],
          [(0.50, 0.05), (0.50, 0.35), (0.50, 0.65), (0.50, 0.95)]],
}


def canvas(run):
    return driver.wait_for("handwriting canvas", lambda: next(iter(run.nodes("手写区")), None), 60)


def draw(run, strokes):
    x0, y0, x1, y1 = driver._bounds(canvas(run))
    side = int(min(x1 - x0, y1 - y0) * 0.85)
    left, top = (x0 + x1 - side) // 2, (y0 + y1 - side) // 2
    for stroke in strokes:
        points = [(left + int(x * side), top + int(y * side)) for x, y in stroke]
        commands = [f"input motionevent DOWN {points[0][0]} {points[0][1]}"]
        commands += [f"input motionevent MOVE {x} {y}" for x, y in points[1:]]
        commands.append(f"input motionevent UP {points[-1][0]} {points[-1][1]}")
        run.d.shell("; ".join(commands))
        time.sleep(0.25)
    time.sleep(2)


def text(run):
    result = run.session.result()
    return None if result is None else result["text"]


def open_page(run):
    run.session.open("text")


def open_panel(run, label):
    run.session.toolbar("menu")
    time.sleep(1.5)

    def entry():
        found = next(iter(run.nodes("手写")), None)
        if found is None:
            run.shot(f"{label}-menu")
        return found
    node = driver.wait_for("handwriting entry in the function menu", entry, 30)
    run.shot(f"{label}-menu")
    run.tap_node(node)
    time.sleep(2)
    run.shot(f"{label}-panel")


def pick_first(run):
    run.session._nodes = {}
    run.session.candidate(0)
    time.sleep(1.5)


def write_word(run, label):
    before = text(run)
    expected = before
    for character, strokes in STROKES.items():
        draw(run, strokes)
        run.shot(f"{label}-written-{ord(character):x}")
        pick_first(run)
        got = text(run)
        added = got[len(expected):] if got is not None and got.startswith(expected) else None
        run.log(step=f"{label}-pick", wanted=character, added=added, editor=got, ok=added == character)
        expected = got if got is not None else expected
        run.shot(f"{label}-committed-{ord(character):x}")


def editing(run, label):
    before = text(run)
    run.tap("退格")
    time.sleep(1.5)
    after = text(run)
    run.log(step=f"{label}-backspace-editor", before=before, after=after, ok=bool(before) and after == before[:-1])
    draw(run, STROKES["人"])
    run.shot(f"{label}-ink")
    run.tap("退格")
    time.sleep(1.5)
    run.shot(f"{label}-ink-after-backspace")
    run.log(step=f"{label}-backspace-ink", editor=text(run), ok=text(run) == after,
            note="撤一笔看前后两张图")
    run.tap("清空")
    time.sleep(1.5)
    run.shot(f"{label}-cleared")
    pick_first(run)
    run.log(step=f"{label}-clear", editor=text(run), ok=text(run) == after, note="清空后点首选位置不应上屏")
    run.tap("键盘")
    time.sleep(2)
    run.shot(f"{label}-keyboard-again")
    run.session._nodes = {}
    tree = run.tree()
    back = run.session.find(driver.ID + "keyboard_view", tree=tree) is not None
    run.log(step=f"{label}-to-keyboard", ok=back and not run.nodes("手写区", tree=tree))


def first_time(run):
    run.session.reset()
    run.session.keep_files = True
    switched = run.step("enable", lambda: run.session.toggle_setting(
        "keyboard", "android.handwriting_enabled", "android.handwriting_enabled", "true"))
    run.log(step="enable", by="settings page" if switched else "preference file", ok=switched)
    if not switched:
        run.session.prefs["android.handwriting_enabled"] = True
        run.session.reset()
    run.shot("setting")
    run.d.shell("input keyevent KEYCODE_HOME")
    open_page(run)
    open_panel(run, "portrait")
    run.log(step="model-missing", texts=run.texts()[:40])
    run.tap("下载")
    time.sleep(3)
    run.shot("resources-page")
    run.log(step="resources-page", top=run.top()[:300])
    run.download(TITLE, MODEL, 600)
    run.d.shell("input keyevent KEYCODE_BACK")
    time.sleep(3)
    run.shot("back-from-download")


def round_(run, label, rotation):
    run.d.shell(f"settings put system accelerometer_rotation 0; settings put system user_rotation {rotation}")
    time.sleep(3)
    run.d.shell(f"am force-stop {ME}; ime enable {run.session.ime}; ime set {run.session.ime}")
    open_page(run)
    open_panel(run, label)
    write_word(run, label)
    editing(run, label)


def offline(run):
    run.d.shell("settings put system user_rotation 0; svc wifi disable; svc data disable", check=False)
    run.d.shell("settings put global airplane_mode_on 1; "
                "am broadcast -a android.intent.action.AIRPLANE_MODE --ez state true", check=False)
    time.sleep(8)
    ping = run.d.shell("ping -c 1 -W 3 8.8.8.8 >/dev/null 2>&1; echo $?", check=False).strip()
    route = run.d.shell("ip route show table all | grep default", check=False).strip()
    run.log(step="offline", ping_exit=ping, default_route=route[:300], ok=ping != "0")
    run.d.shell(f"am force-stop {ME}; ime enable {run.session.ime}; ime set {run.session.ime}")
    open_page(run)
    open_panel(run, "offline")
    write_word(run, "offline")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--out", required=True)
    args = parser.parse_args()
    run = common.Run(args.out, {})
    run.log(api=run.api, image=run.d.shell("getprop ro.build.fingerprint").strip())
    if run.step("download", lambda: first_time(run)):
        run.step("portrait", lambda: round_(run, "portrait", 0))
        run.step("landscape", lambda: round_(run, "landscape", 1))
        run.step("offline", lambda: offline(run))
    run.save("logcat.txt", run.d.shell("logcat -d -t 8000", check=False))


main()
