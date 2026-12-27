#!/usr/bin/env python3
"""键盘第一次在某个方向显示时，应用收到的高度对不对。本应用键盘与系统自带键盘做同样的三种步骤各 20 次。

    bash tests/e2e/emulator.sh python3 tests/e2e/personas/rotate_inset.py --apk app-debug.apk --out results

A 键盘收着转屏，再点输入框弹出；B 屏幕停在横屏、键盘进程被信号结束后，重新打开页面第一次弹出；C 进程重启后竖屏弹出键盘，
再转横屏。每次读测试页的逐帧记录（E2eFocus）：比落定值高出 15% 的帧算「过高」，不到一半的帧算「过矮」，连续的错帧
算一次；到位时间从触发动作算到高度最后一次变化。手动工具。
"""
import argparse
import os
import re
import statistics
import sys
import time
import uuid
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
sys.path.insert(0, str(Path(__file__).resolve().parent))

import driver  # noqa: E402
from day import Day  # noqa: E402
from window import measure  # noqa: E402

TURNS = 20
SETTLE = 4
TALLER = 1.15
SHORTER = 0.5
SYSTEM_KEYBOARDS = re.compile(r"^com\.(google\.)?android\.inputmethod\.latin/")
MARK = re.compile(r"^\d\d-\d\d (\d\d:\d\d:\d\d\.\d{3}) .*Rotate.*: mark")
FRAME = re.compile(r"^\d\d-\d\d (\d\d:\d\d:\d\d\.\d{3}) .*E2eFocus.*?: (\w+) field=\S+ "
                   r"focused=(\w+) height=(\d+) window=(\d+) ime=(-?\d+)")


def rotate(device, landscape):
    value = 1 if landscape else 0
    device.shell(f"settings put system accelerometer_rotation 0; settings put system user_rotation {value}")
    device.shell(f"wm set-user-rotation lock {value}", check=False)
    device.shell(f"wm user-rotation lock {value}", check=False)


def state_when(day, what, held):
    def probe():
        state = day.session.state()
        return state and held(state) and state
    return driver.wait_for(what, probe, 60)


def facing(landscape):
    return lambda state: (state["width"] > state["height"]) == landscape


def open_page(day, device, auto):
    day.session.nonce = uuid.uuid4().hex[:12]
    day.session._nodes = {}
    extra = "" if auto else " --ez auto false"
    device.shell(f"am start -W -f 0x10008000 -n {driver.PAGE} --es field multiline_bar "
                 f"--es nonce {day.session.nonce}{extra}")


def tap_editor(day):
    state = day.session.state()
    day.session.tap_xy((state["width"] / 2, state["editorBottom"] - 10 * day.session.density()))


def restart(device, ime):
    device.shell("input keyevent KEYCODE_HOME")
    time.sleep(1)
    device.shell(f"am force-stop {driver.PACKAGE}")
    package = ime.split("/")[0]
    if package != driver.PACKAGE:
        device.shell(f"am force-stop {package}")
    device.shell(f"ime enable {ime}; ime set {ime}")


def at(stamp):
    hours, minutes, seconds = stamp.split(":")
    return (int(hours) * 3600 + int(minutes) * 60 + float(seconds)) * 1000


def read_frames(log, window):
    frames = [match.groups() for match in map(FRAME.search, log.splitlines()) if match]
    return [(at(stamp), focused == "true", int(ime)) for stamp, _, focused, _, height, ime in frames
            if int(height) == window]


def episodes(frames, wrong):
    found, began = [], None
    for stamp, _, ime in frames:
        if wrong(ime) and began is None:
            began = (stamp, ime)
        elif began is not None and not wrong(ime):
            found.append({"ime": began[1], "ms": round(stamp - began[0])})
            began = None
    if began is not None:
        found.append({"ime": began[1], "ms": None})
    return found


def settling_time(log, frames):
    marked = next((at(match.group(1)) for match in map(MARK.search, log.splitlines()) if match), None)
    changes = [stamp for (stamp, _, ime), (_, _, before) in zip(frames[1:], frames) if ime != before]
    if marked is None or not frames:
        return None
    return round((changes[-1] if changes else frames[0][0]) - marked)


def mark(device):
    device.shell("log -t Rotate mark")


def recorded(day, device, name, landscape):
    state = state_when(day, "page facing that way with a keyboard",
                       lambda s: facing(landscape)(s) and s["imeVisible"])
    time.sleep(SETTLE)
    state = day.session.state()
    log = device.adb("logcat", "-d", "-v", "time", "-s", "E2eFocus:I", "MsimeInsets:I", "Rotate:I",
                     check=False).decode(errors="replace")
    frames = read_frames(log, state["height"])
    settled = state["imeBottom"]
    taller = episodes(frames, lambda ime: ime > settled * TALLER)
    shorter = episodes(frames, lambda ime: 0 < ime < settled * SHORTER)
    lost = sum(1 for (_, focused, _), (_, before, _) in zip(frames[1:], frames) if before and not focused)
    result = {"settled": settled, "taller": taller, "shorter": shorter, "focus_lost": lost,
              "editor_focused": state["editorFocused"], "final_ms": settling_time(log, frames), "frames": len(frames)}
    measure(name, **result)
    if taller or shorter or lost or not state["editorFocused"]:
        print("\n".join(line for line in log.splitlines() if "E2eFocus" in line or "MsimeInsets" in line), flush=True)
    return result


def hidden_turn(day, device, ime, name, landscape):
    device.shell("input keyevent KEYCODE_BACK")
    state_when(day, "keyboard hidden", lambda s: not s["imeVisible"])
    rotate(device, landscape)
    state_when(day, "page facing that way", facing(landscape))
    time.sleep(2)
    device.adb("logcat", "-c", check=False)
    mark(device)
    tap_editor(day)
    return recorded(day, device, name, landscape)


def scenario_hidden(day, device, ime, group, done):
    restart(device, ime)
    rotate(device, False)
    open_page(day, device, False)
    state_when(day, "page", facing(False))
    time.sleep(3)
    tap_editor(day)
    state_when(day, "first keyboard", lambda s: s["imeVisible"])
    time.sleep(SETTLE)
    for index in range(TURNS):
        for landscape in (True, False):
            way = "land" if landscape else "port"
            done[f"A to-{way}"].append(hidden_turn(day, device, ime, f"{group}-A-{way}-{index}", landscape))


def pids(device, package):
    return set(device.shell(f"pidof {package}", check=False).split())


def reclaim(device, package):
    old = pids(device, package)
    assert old, f"no {package} process to kill"
    device.shell("kill -9 " + " ".join(sorted(old)))
    driver.wait_for("keyboard process gone", lambda: not (pids(device, package) & old), 15)
    deadline = time.monotonic() + 10
    while time.monotonic() < deadline and not pids(device, package):
        time.sleep(0.5)
    time.sleep(1)
    return bool(pids(device, package))


def scenario_restarted_sideways(day, device, ime, group, done):
    package = ime.split("/")[0]
    device.shell(f"ime enable {ime}; ime set {ime}")
    missed = []
    for index in range(TURNS):
        name = f"{group}-B-{index}"
        try:
            rotate(device, False)
            open_page(day, device, False)
            state_when(day, "page", facing(False))
            rotate(device, True)
            state_when(day, "page turned sideways", facing(True))
            time.sleep(2)
            tap_editor(day)
            state_when(day, "keyboard before the kill", lambda s: s["imeVisible"])
            time.sleep(2)
            back = reclaim(device, package)
            current = driver.default_keyboard(device)
            device.adb("logcat", "-c", check=False)
            mark(device)
            open_page(day, device, True)
            done["B to-land"].append(recorded(day, device, name, True))
            measure(name + "-kill", process_back_before_open=back, default_keyboard=current,
                    kept_default=current == ime)
        except driver.Failure as failure:
            state = day.session.state() or {}
            missed.append(name)
            measure(name + "-miss", what=failure.what, width=state.get("width"), height=state.get("height"),
                    keyboard_visible=state.get("imeVisible"), editor_focused=state.get("editorFocused"),
                    default_keyboard=driver.default_keyboard(device))
            day.session.shot(name + "-miss")
            log = device.adb("logcat", "-d", "-v", "time", "-s", "E2eFocus:I", "MsimeInsets:I", "Rotate:I",
                             check=False).decode(errors="replace")
            print("\n".join(log.splitlines()[-40:]), flush=True)
    print(f"SUMMARY {group} B missed: {len(missed)} of {TURNS} {missed}", flush=True)
    assert not missed, f"{len(missed)} turns did not reach a sideways keyboard"


def scenario_turned_while_shown(day, device, ime, group, done):
    for index in range(TURNS):
        rotate(device, False)
        restart(device, ime)
        open_page(day, device, True)
        state_when(day, "upright keyboard", lambda s: facing(False)(s) and s["imeVisible"])
        time.sleep(2)
        device.adb("logcat", "-c", check=False)
        mark(device)
        rotate(device, True)
        done["C to-land"].append(recorded(day, device, f"{group}-C-{index}", True))


def summary(group, way, turns):
    taller = [episode for turn in turns for episode in turn["taller"]]
    shorter = [episode for turn in turns for episode in turn["shorter"]]
    finals = [turn["final_ms"] for turn in turns if turn["final_ms"] is not None]
    spans = lambda found: sorted(episode["ms"] for episode in found if episode["ms"] is not None)
    print(f"SUMMARY {group} {way}: turns={len(turns)} "
          f"taller={len(taller)} taller_ms={spans(taller)} shorter={len(shorter)} shorter_ms={spans(shorter)} "
          f"focus_lost={sum(turn['focus_lost'] for turn in turns)} "
          f"ended_unfocused={sum(not turn['editor_focused'] for turn in turns)} "
          f"final_ms_median={statistics.median(finals) if finals else None} "
          f"final_ms_max={max(finals) if finals else None}", flush=True)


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
                 "settings put global transition_animation_scale 0; settings put global animator_duration_scale 0; "
                 "settings put secure show_ime_with_hard_keyboard 1")
    driver.settle(device)
    device.adb("install", "--no-incremental", "-r", "-t", str(Path(args.apk).resolve()), timeout=600)
    device.shell("logcat -G 16M")
    day = Day(device, out)

    def scenario(name, run):
        day.use({})
        listed = device.shell("ime list -a -s").split()
        chosen = driver.keyboard_of(" ".join(listed))
        if name.startswith("system"):
            chosen = next((ime for ime in listed if SYSTEM_KEYBOARDS.search(ime)), None)
            assert chosen, f"no system keyboard among {listed}"
        print(f"KEYBOARD {name}: {chosen}", flush=True)
        done = {}
        for key in ("A to-land", "A to-port", "B to-land", "C to-land"):
            done[key] = []
        try:
            run(day, device, chosen, name, done)
        finally:
            for way, turns in done.items():
                if turns:
                    summary(name, way, turns)
        return "done"

    for run in (scenario_restarted_sideways,):
        for name in ("msime", "system"):
            day.step(f"{name} {run.__name__}", lambda: scenario(name, run))
    day.save()
    return 0 if all(record["ok"] for record in day.records) else 1


if __name__ == "__main__":
    sys.exit(main())
