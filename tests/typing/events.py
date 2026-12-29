import argparse
import json
import math

import geometry
import spelling


def page_positions(geo, layout, phone, scroll):
    keys = geo.keys(layout, phone, scroll=scroll)
    keys.update(geo.candidates(keys, phone))
    scale = geo.phone(phone)["px_per_mm"]
    return {name: [c * scale for c in geometry.center(rect)] for name, rect in keys.items()}


def lines(case, keyboard, geo, phone="reference", measured=None, clean=False):
    scale = geo.phone(phone)["px_per_mm"]
    pages = {}

    def at(touch, key):
        page, scroll = touch.get("page", keyboard), touch.get("scroll", 0)
        if (page, scroll) not in pages:
            if measured is None:
                layout = page if page in ("numbergrid", "numberpage") else spelling.layout_of(page)
                pages[page, scroll] = page_positions(geo, layout, phone, scroll)
            else:
                pages[page, scroll] = measured.get(page, {})
        if key not in pages[page, scroll]:
            raise ValueError(f"键位里缺 {page} 页的 {key!r}")
        return pages[page, scroll][key]

    touched = []
    for stroke in case["strokes"]:
        if clean and stroke["injected"]:
            continue
        x, y = at(stroke, stroke["key"])
        offset, up = ((0, 0), (0, 0)) if clean else (stroke["mm"], stroke["up"])
        touched.append((stroke["at"], stroke["hold"], (x + offset[0] * scale, y + offset[1] * scale),
                        (x + up[0] * scale, y + up[1] * scale), stroke))
    for ghost in () if clean else case["ghosts"]:
        if ghost["anchor"]:
            x, y = at(ghost, ghost["anchor"]["key"])
            point = x + ghost["anchor"]["mm"][0] * scale, y + ghost["anchor"]["mm"][1] * scale
        else:
            point = ghost["screen"][0] * scale, ghost["screen"][1] * scale
        touched.append((ghost["at"], ghost["hold"], point, point, ghost))
    events, busy = [], {}
    for down, hold, start, end, touch in sorted(touched, key=lambda t: t[0]):
        down, up = round(down), round(down + max(10, hold))
        pointer = 0
        while busy.get(pointer, -1) >= down:
            pointer += 1
        busy[pointer] = up
        shape = f"{touch['major'] * scale:.0f} {touch['minor'] * scale:.0f} {math.radians(touch['orient']):.2f}"
        events.append((down, 1, f"D {pointer} {start[0]:.1f} {start[1]:.1f} {shape}"))
        for share in (0.45, 0.85):
            moment = int(down + (up - down) * share)
            if down < moment < up:
                x, y = (a + (b - a) * share for a, b in zip(start, end))
                events.append((moment, 2, f"M {pointer} {x:.1f} {y:.1f} {shape}"))
        events.append((up, 0, f"U {pointer} {end[0]:.1f} {end[1]:.1f} {shape}"))
    events.sort(key=lambda e: (e[0], e[1]))
    return "".join(f"{moment} {line}\n" for moment, _, line in events)


def main(arguments=None):
    parser = argparse.ArgumentParser(description="把场景里的一例变成多指注入器的事件行")
    parser.add_argument("touches", help="scenarios.py 写出的文件（format 2）")
    parser.add_argument("index", type=int)
    parser.add_argument("--phone", default="reference", help="按哪个机型换算像素")
    parser.add_argument("--layout", help="实量的键位 JSON：{页: {键: [x 像素, y 像素]}}")
    parser.add_argument("--clean", action="store_true", help="不带偏移、注入和第二触点")
    parser.add_argument("--geometry", help="换一份键位几何数据")
    options = parser.parse_args(arguments)
    with open(options.touches, encoding="utf-8") as source:
        doc = json.load(source)
    measured = None
    if options.layout:
        with open(options.layout, encoding="utf-8") as source:
            measured = json.load(source)
    try:
        print(lines(doc["cases"][options.index], doc["keyboard"], geometry.load(options.geometry), options.phone,
                    measured, options.clean), end="")
    except (ValueError, IndexError) as error:
        parser.error(str(error))


if __name__ == "__main__":
    main()
