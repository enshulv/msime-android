import json
import math
import os

DEFAULT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "geometry.json")
SPACING = ("side_dp", "column_gap_dp", "row_gap_dp", "columns", "height_dp", "rows")
PHONE = ("width_dp", "mm_per_dp", "px_per_mm", "bottom_mm")


def center(rect):
    return (rect[0] + rect[2]) / 2, (rect[1] + rect[3]) / 2


def distance(rect, x, y):
    return math.hypot(max(rect[0] - x, x - rect[2], 0), max(rect[1] - y, y - rect[3], 0))


def hit(keys, x, y):
    return min(keys, key=lambda name: (distance(keys[name], x, y), math.dist(center(keys[name]), (x, y))))


def require(entry, names, where):
    missing = [name for name in names if name not in entry]
    if missing:
        raise ValueError(f"几何数据 {where} 缺少 {', '.join(missing)}")


class Geometry:
    def __init__(self, data):
        require(data, ("candidate_bar", "phones", "layouts"), "顶层")
        for name, phone in data["phones"].items():
            require(phone, PHONE, name)
        for name, layout in data["layouts"].items():
            require(layout, SPACING, name)
            if not layout["rows"] or not all(layout["rows"]):
                raise ValueError(f"几何数据 {name} 有空行")
        if "reference" not in data["phones"] or "qwerty" not in data["layouts"]:
            raise ValueError("几何数据要有 reference 机型和 qwerty 布局")
        require(data["candidate_bar"], ("height_dp", "width_dp", "count"), "candidate_bar")
        self.data = data
        self.digits_page = data.get("digits_page", "numbergrid")
        self.identity = json.dumps(data, sort_keys=True)
        self.phones = tuple(data["phones"])
        box = self.keys("qwerty")
        self.pitch = (center(box["w"])[0] - center(box["q"])[0], center(box["a"])[1] - center(box["q"])[1])

    def __eq__(self, other):
        return isinstance(other, Geometry) and self.identity == other.identity

    def __hash__(self):
        return hash(self.identity)

    def phone(self, name):
        if name not in self.data["phones"]:
            raise ValueError(f"没有这个机型：{name}")
        return self.data["phones"][name]

    def width(self, phone="reference"):
        entry = self.phone(phone)
        return entry["width_dp"] * entry["mm_per_dp"]

    def column(self, layout, phone="reference", height=1.0):
        style = self.data["layouts"].get(layout, {})
        if "column" not in style:
            return (), 0, 0.0
        items, item = style["column"]["items"], style["column"]["item_dp"]
        rows = len(style["rows"])
        gap = style["row_gap_dp"]
        row_height = (style["height_dp"] * height - gap * (rows - 1)) / rows
        reach = style.get("column_rows", rows) * (row_height + gap) - gap
        visible = len(items)
        if visible * item > reach:
            visible = max(1, int(reach / item + 0.1))
            item = reach / visible
        return items, visible, item * self.phone(phone)["mm_per_dp"]

    def keys(self, layout, phone="reference", height=1.0, scroll=0):
        if layout not in self.data["layouts"]:
            raise ValueError(f"几何数据里没有布局：{layout}")
        screen, style = self.phone(phone), self.data["layouts"][layout]
        mm, width = screen["mm_per_dp"], screen["width_dp"]
        rows, side, column_gap = style["rows"], style["side_dp"], style["column_gap_dp"]
        total_height, row_gap, columns = style["height_dp"] * height, style["row_gap_dp"], style["columns"]
        row_height = (total_height - row_gap * (len(rows) - 1)) / len(rows)
        top = screen["bottom_mm"] / mm - total_height
        placed = {}
        for index, row in enumerate(rows):
            start = style.get("leading", 0) * width if index < style.get("column_rows", len(rows)) else 0
            room = width - start
            weight = sum(w for _, w in row)
            inner = room - side * 2 - column_gap * (len(row) - 1)
            if columns:
                unit = min((room - side * 2 - column_gap * (columns - 1)) / columns, inner / weight)
                x = start + (room - (unit * weight + column_gap * (len(row) - 1))) / 2
            else:
                unit, x = inner / weight, start + side
            y = top + index * (row_height + row_gap)
            for name, w in row:
                placed[name] = (x * mm, y * mm, (x + unit * w) * mm, (y + row_height) * mm)
                x += unit * w + column_gap
        items, visible, item = self.column(layout, phone, height)
        if items:
            first = min(scroll, len(items) - visible)
            right = style["column"]["fraction"] * width * mm
            for slot, name in enumerate(items[first:first + visible]):
                placed[name] = (side * mm, top * mm + slot * item, right, top * mm + (slot + 1) * item)
        return placed

    def candidates(self, keys, phone="reference"):
        mm, bar = self.phone(phone)["mm_per_dp"], self.data["candidate_bar"]
        top = min(rect[1] for rect in keys.values())
        width, height = bar["width_dp"] * mm, bar["height_dp"] * mm
        return {f"cand{i + 1}": (i * width, top - height, (i + 1) * width, top) for i in range(bar["count"])}


def read(path):
    with open(path, encoding="utf-8") as source:
        data = json.load(source)
    if "base" not in data:
        return data
    merged = read(os.path.join(os.path.dirname(os.path.abspath(path)), data["base"]))
    for name, row in data.get("last_rows", {}).items():
        if name not in merged["layouts"]:
            raise ValueError(f"几何数据里没有布局：{name}")
        merged["layouts"][name]["rows"][-1] = row
    merged.update({key: value for key, value in data.items() if key not in ("base", "last_rows")})
    return merged


def load(path=None):
    return Geometry(read(path or DEFAULT))
