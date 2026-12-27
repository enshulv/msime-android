#!/usr/bin/env python3
"""横竖屏来回转，本应用键盘与系统自带键盘各转同样的次数，比应用收到的键盘高度。

    bash tests/e2e/emulator.sh python3 tests/e2e/personas/rotate_inset.py --apk app-debug.apk --out results

每次转屏后读测试页的逐帧记录（E2eFocus）。比落定值高出 15% 的帧算「过高」，不到一半的帧算「过矮」；连续的错帧
算一次，时长算到下一条正常的帧。到位时间从新页面的第一条记录算到高度最后一次变化。手动工具。
"""
import argparse
import os
import re
import statistics
import sys
import time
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
FRAME = re.compile(r"^\d\d-\d\d (\d\d:\d\d:\d\d\.\d{3}) .*E2eFocus.*?: (\w+) field=\S+ "
                   r"focused=(\w+) height=(\d+) window=(\d+) ime=(-?\d+)")


def wait_keyboard(day, landscape):
    def turned():
        state = day.session.state()
        return state and (state["width"] > state["height"]) == landscape and state["imeVisible"]
    driver.wait_for("keyboard after the turn", turned, 60)


def rotate(device, landscape):
    value = 1 if landscape else 0
    device.shell(f"settings put system accelerometer_rotation 0; settings put system user_rotation {value}")
    device.shell(f"wm set-user-rotation lock {value}", check=False)
    device.shell(f"wm user-rotation lock {value}", check=False)


def restore_focus(day):
    state = day.session.state()
    if state["editorFocused"]:
        return
    day.session.tap_xy((state["width"] / 2, state["editorBottom"] - 10 * day.session.density()))
    driver.wait_for("editor focus", lambda: day.session.state()["editorFocused"])
    time.sleep(2)


def at(stamp):
    hours, minutes, seconds = stamp.split(":")
    return (int(hours) * 3600 + int(minutes) * 60 + float(seconds)) * 1000


def read_frames(log):
    frames = [match.groups() for match in map(FRAME.search, log.splitlines()) if match]
    fresh = next((i for i, frame in enumerate(frames) if frame[4] == "0"), 0)
    return [(at(stamp), focused == "true", int(ime)) for stamp, _, focused, _, _, ime in frames[fresh:]]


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


def settling_time(frames):
    changes = [stamp for (stamp, _, ime), (_, _, before) in zip(frames[1:], frames) if ime != before]
    return round(changes[-1] - frames[0][0]) if changes else 0


def one_turn(day, device, group, index, landscape):
    restore_focus(day)
    device.adb("logcat", "-c", check=False)
    rotate(device, landscape)
    wait_keyboard(day, landscape)
    time.sleep(SETTLE)
    log = device.adb("logcat", "-d", "-v", "time", "-s", "E2eFocus:I", "MsimeInsets:I",
                     check=False).decode(errors="replace")
    frames = read_frames(log)
    settled = day.session.state()["imeBottom"]
    taller = episodes(frames, lambda ime: ime > settled * TALLER)
    shorter = episodes(frames, lambda ime: 0 < ime < settled * SHORTER)
    lost = sum(1 for (_, focused, _), (_, before, _) in zip(frames[1:], frames) if before and not focused)
    name = f"{group}-{'land' if landscape else 'port'}-{index}"
    result = {"settled": settled, "taller": taller, "shorter": shorter, "focus_lost": lost,
              "final_ms": settling_time(frames) if frames else None, "frames": len(frames)}
    measure(name, **result)
    if taller or shorter or lost:
        print("\n".join(line for line in log.splitlines() if "E2eFocus" in line or "MsimeInsets" in line), flush=True)
    return result


def summary(group, landscape, turns):
    taller = [episode for turn in turns for episode in turn["taller"]]
    shorter = [episode for turn in turns for episode in turn["shorter"]]
    finals = [turn["final_ms"] for turn in turns if turn["final_ms"] is not None]
    spans = lambda found: sorted(episode["ms"] for episode in found if episode["ms"] is not None)
    print(f"SUMMARY {group} to-{'landscape' if landscape else 'portrait'}: turns={len(turns)} "
          f"taller={len(taller)} taller_ms={spans(taller)} shorter={len(shorter)} shorter_ms={spans(shorter)} "
          f"focus_lost={sum(turn['focus_lost'] for turn in turns)} "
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

    def group(name):
        day.use({})
        if name == "system":
            listed = device.shell("ime list -a -s").split()
            chosen = next((ime for ime in listed if SYSTEM_KEYBOARDS.search(ime)), None)
            assert chosen, f"no system keyboard among {listed}"
            device.shell(f"ime enable {chosen}; ime set {chosen}")
        print(f"KEYBOARD {name}: {driver.default_keyboard(device)}", flush=True)
        rotate(device, False)
        day.session.start_page("multiline_bar")
        wait_keyboard(day, False)
        time.sleep(10)
        turns = {True: [], False: []}
        for index in range(TURNS):
            for landscape in (True, False):
                turns[landscape].append(one_turn(day, device, name, index, landscape))
        day.session.shot(f"{name}-end")
        for landscape, done in turns.items():
            summary(name, landscape, done)
        return "done"

    for name in ("msime", "system"):
        day.step(name, lambda: group(name))
    day.save()
    return 0 if all(record["ok"] for record in day.records) else 1


if __name__ == "__main__":
    sys.exit(main())
