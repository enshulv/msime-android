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
    "人": [[(0.55, 0.10), (0.49, 0.30), (0.40, 0.50), (0.27, 0.69), (0.08, 0.86)],
          [(0.47, 0.36), (0.58, 0.58), (0.72, 0.75), (0.94, 0.88)]],
    "中": [[(0.18, 0.22), (0.20, 0.40), (0.22, 0.58)],
          [(0.18, 0.22), (0.50, 0.21), (0.82, 0.20), (0.80, 0.39), (0.78, 0.58)],
          [(0.22, 0.56), (0.50, 0.55), (0.78, 0.54)],
          [(0.50, 0.02), (0.50, 0.34), (0.50, 0.66), (0.50, 0.98)]],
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


def keyboard_within(run, seconds):
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        if (run.session.state() or {}).get("imeVisible"):
            return True
        time.sleep(0.5)
    return False


def open_page(run):
    """键盘 30 秒没出来记一条失败，再用用户会做的动作唤它，让后面的手写照样验得到。"""
    run.session.start_page("text")
    if not keyboard_within(run, 30):
        run.shot(f"keyboard-stuck-{int(time.time())}")
        run.log(step="keyboard-stuck", ok=False)

        def tap():
            fields = [n for n in run.system_dump().iter("node") if "EditText" in (n.get("class") or "")]
            if fields:
                run.tap_node(fields[0])

        def lock():
            run.d.shell("input keyevent KEYCODE_SLEEP")
            time.sleep(3)
            run.d.shell("input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard")

        for name, action in (("tap", tap), ("lock", lock), ("reopen", lambda: run.session.start_page("text"))):
            action()
            if keyboard_within(run, 8):
                run.log(step="keyboard-back", by=name)
                break
    run.session.await_keyboard("text", 30)


def whole_card(run):
    """菜单里「手写」那张卡片整张露在外面时返回它，否则返回 None。"""
    tree = run.tree()
    height = int(run.d.shell("wm size").split()[-1].split("x")[run.landscape() is False])
    for card in tree.iter("node"):
        if any(child.get("text") == "手写" for child in card):
            whole = card.get("bounds") == card.get("full")
            if whole and driver._bounds(card)[3] <= height - 130:
                return card
    return None


def open_panel(run, label):
    run.session.toolbar("menu")
    time.sleep(1.5)
    for attempt in range(12):
        card = whole_card(run)
        if card is not None:
            break
        seen = run.nodes("中文标点") or run.nodes("表情") or run.nodes("剪贴板") or run.nodes("手写")
        x, y = (driver._bounds(seen[-1])[0] + 40, driver._bounds(seen[-1])[1]) if seen else (540, 1800)
        run.d.shell(f"input swipe {x} {y} {x} {max(y - 250, 100)} 500")
        time.sleep(1.5)
    run.shot(f"{label}-menu")
    if card is None:
        raise driver.Failure("handwriting card in the function menu", "whole card on screen", "never fully shown")
    run.tap_node(card)
    canvas(run)
    time.sleep(1)
    run.shot(f"{label}-panel")


def enable(run):
    """按用户的路走：设置首页，进「键盘」，滑到开关处拨开。"""
    run.d.shell(f"am start -W -f 0x10008000 -n {driver.SETTINGS}")
    run.tap("键盘", timeout=60)
    time.sleep(2)
    run.shot("setting-keyboard-page")
    def switch():
        found = common.find_switch(run.tree(), "手写输入")
        if found is None:
            run.d.shell("input swipe 30 1800 30 1200 500")
            time.sleep(1.5)
        return found
    node = driver.wait_for("switch of 手写输入 fully on screen", switch, 90)
    run.shot("setting-before-toggle")
    run.tap_node(node)
    run.session.expect_pref("android.handwriting_enabled", lambda v: v == "true", "true")


def pick(run, index):
    run.session._nodes = {}
    run.session.candidate(index)
    time.sleep(1.5)


def page_size(run):
    x0, _, x1, _ = run.session.bounds("candidate_view", refresh=True)
    density = run.session.density()
    return max(4, min(8, int((x1 - x0 - 47 * density) / (60 * density) + 0.5)))


def write_word(run, label):
    """目标字在第一页候选里就算过，另记它排第几。候选是画出来的，逐个点了看上屏的是哪个字。"""
    expected = text(run)
    for character, strokes in STROKES.items():
        rank, tried, slots = None, [], 1
        index = 0
        while index < slots and rank is None:
            draw(run, strokes)
            if index == 0:
                run.shot(f"{label}-written-{ord(character):x}")
                slots = page_size(run)
            pick(run, index)
            got = text(run)
            added = got[len(expected):] if got is not None and got.startswith(expected) else None
            tried.append(added)
            if added == character:
                rank, expected = index + 1, got
            elif added:
                run.tap("退格")
                time.sleep(1.0)
                if text(run) != expected:
                    raise driver.Failure(f"undo a wrong candidate of {character}", expected, text(run))
            else:
                run.tap("清空")
                time.sleep(1.0)
            index += 1
        run.log(step=f"{label}-pick", wanted=character, rank=rank, picked=tried, editor=text(run), ok=rank is not None)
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
    tree = run.tree()
    gone = run.session.find(driver.ID + "candidate_view", tree=tree) is None
    run.log(step=f"{label}-clear", editor=text(run), candidates_gone=gone, ok=gone and text(run) == after)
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
    switched = run.step("enable", lambda: enable(run))
    run.log(step="enable-by", by="settings page" if switched else "preference file")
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
    else:
        for skipped in ("portrait", "landscape", "offline"):
            run.log(step=skipped, ok=False, note="not run")
            print(f"BAD {skipped}: not run", flush=True)
    run.save("logcat.txt", run.d.shell("logcat -d -t 8000", check=False))
    run.finish()


main()
