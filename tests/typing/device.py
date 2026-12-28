import argparse
import math
import re
import subprocess
import time
import xml.etree.ElementTree as ElementTree

import keys
import report

CLEAR_ALL = "input keycombination 113 29; input keyevent 67"
DUMP = "uiautomator dump /sdcard/typing.xml >/dev/null && cat /sdcard/typing.xml"


class Adb:
    def __init__(self, adb="adb", serial=None):
        self.command = [adb] + (["-s", serial] if serial else [])

    def shell(self, script):
        done = subprocess.run(self.command + ["shell", script], capture_output=True, timeout=600)
        if done.returncode:
            raise SystemExit(f"adb 失败：{done.stderr.decode('utf-8', 'replace')}")
        return done.stdout.decode("utf-8", "replace")


def between(a, b, share):
    return a[0] + (b[0] - a[0]) * share, a[1] + (b[1] - a[1]) * share


def point(layout, position):
    x, y = position
    row = min(2, max(0, int(y)))
    x += layout["row_offsets"][row] - keys.ROWS[row][1]
    corners = layout["corners"]
    top = between(corners["top_left"], corners["top_right"], x / 10)
    bottom = between(corners["bottom_left"], corners["bottom_right"], x / 10)
    px, py = between(top, bottom, y / 3)
    return round(px), round(py)


def commands(layout, strokes, density):
    script = []
    for stroke in strokes:
        cx, cy = keys.CENTERS[stroke["key"]]
        x, y = point(layout, (cx + stroke["dx"], cy + stroke["dy"]))
        reach = stroke["drift"] * density / 160
        turn = math.radians(stroke["angle"])
        to_x, to_y = round(x + reach * math.cos(turn)), round(y + reach * math.sin(turn))
        script.append(f"input swipe {x} {y} {to_x} {to_y} {stroke['hold']}")
        if stroke["gap"] > 0:
            script.append(f"sleep {stroke['gap'] / 1000:.3f}")
    return script


def field(device):
    dumped = device.shell(DUMP)
    found = ElementTree.fromstring(dumped[dumped.index("<hierarchy"):dumped.rindex(">") + 1])
    for node in found.iter("node"):
        if node.get("focused") == "true" and node.get("class", "").endswith("EditText"):
            return node.get("text", "")
    raise SystemExit("找不到取得焦点的编辑框：打开一个能打字的页面，点一下输入框")


def clear(device, layout, empty, deletes):
    device.shell(CLEAR_ALL)
    if empty is None or field(device) == empty:
        return
    x, y = layout["delete"]
    device.shell("; ".join([f"input tap {x} {y}"] * deletes) + "; " + CLEAR_ALL)
    if field(device) != empty:
        raise SystemExit(f"清不空编辑框，里面还是：{field(device)!r}")


def play(device, layout, cases, settle=0.8, progress=lambda done: None):
    density = int(re.findall(r"density: (\d+)", device.shell("wm density"))[-1])
    clear(device, layout, None, 0)
    empty = field(device)
    deletes = 5 + max((len(case["strokes"]) for case in cases), default=0)
    results = []
    for case in cases:
        clear(device, layout, empty, deletes)
        space_x, space_y = layout["space"]
        device.shell("; ".join(commands(layout, case["strokes"], density) + [f"input tap {space_x} {space_y}"]))
        time.sleep(settle)
        text = field(device)
        text = "" if text == empty else text.strip()
        results.append(dict(top=[text] if text else [], ranked=False))
        progress(len(results))
    return results


def main():
    parser = argparse.ArgumentParser(description="把落点放到设备上当前的输入法，读回编辑框")
    parser.add_argument("touches")
    parser.add_argument("layout", help="被测键盘的布局描述 JSON")
    parser.add_argument("--adb", default="adb")
    parser.add_argument("--serial")
    parser.add_argument("--profile", action="append", help="只放这一档，可重复")
    parser.add_argument("--limit", type=int, help="每档只放前几句")
    parser.add_argument("--settle", type=float, default=0.8, help="点空格之后等几秒再读")
    parser.add_argument("--out", help="把逐句结果写成 JSON")
    parser.add_argument("--against", help="和以前写出的逐句结果对照")
    options = parser.parse_args()
    doc = report.load(options.touches)
    taken, cases = {}, []
    for case in doc["cases"]:
        name = case["profile"]
        taken[name] = taken.get(name, 0) + 1
        if (not options.profile or name in options.profile) and (not options.limit or taken[name] <= options.limit):
            cases.append(case)
    device = Adb(options.adb, options.serial)
    results = play(device, report.load(options.layout), cases, options.settle,
                   lambda done: print(f"\r{done}/{len(cases)}", end="", flush=True))
    print()
    report.finish(cases, report.outcomes(cases, results), options.out, options.against)


if __name__ == "__main__":
    main()
