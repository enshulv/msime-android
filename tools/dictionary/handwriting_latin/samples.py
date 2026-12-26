import math
import os
import random

SIDE = 1000
FILL = 0.8
SPACING = 0.06
GLYPHS = os.path.join(os.path.dirname(os.path.abspath(__file__)), "futural.jhf")
LABELS = (
    [chr(code) for code in range(ord("A"), ord("Z") + 1)]
    + [chr(code) for code in range(ord("a"), ord("z") + 1)]
    + [str(digit) for digit in range(10)]
    + list("?!:;-()/@&#+=%*$\"<>")
)
SEEDS = {"train": 1, "held-out": 2}


def decode(record):
    pairs = record[10:]
    strokes, current = [], []
    for index in range(0, len(pairs), 2):
        pair = pairs[index : index + 2]
        if pair == " R":
            strokes.append(current)
            current = []
            continue
        current.append((float(ord(pair[0]) - ord("R")), float(ord(pair[1]) - ord("R"))))
    strokes.append(current)
    return [stroke for stroke in strokes if stroke]


def load_glyphs(path=GLYPHS):
    with open(path, encoding="ascii") as source:
        records = [line.rstrip("\r\n") for line in source if line.strip()]
    return {chr(32 + index): decode(record) for index, record in enumerate(records[:95])}


def place(strokes):
    xs = [x for stroke in strokes for x, _ in stroke]
    ys = [y for stroke in strokes for _, y in stroke]
    long_side = max(max(xs) - min(xs), max(ys) - min(ys))
    scale = SIDE * FILL / long_side if long_side > 0 else 0.0
    middle_x, middle_y = (min(xs) + max(xs)) / 2, (min(ys) + max(ys)) / 2
    return [
        [
            (math.floor(SIDE / 2 + (x - middle_x) * scale + 0.5), math.floor(SIDE / 2 + (y - middle_y) * scale + 0.5))
            for x, y in stroke
        ]
        for stroke in strokes
    ]


def cut_corners(stroke):
    if len(stroke) < 3:
        return stroke
    smoothed = [stroke[0]]
    for (ax, ay), (bx, by) in zip(stroke, stroke[1:]):
        smoothed.append((ax * 0.75 + bx * 0.25, ay * 0.75 + by * 0.25))
        smoothed.append((ax * 0.25 + bx * 0.75, ay * 0.25 + by * 0.75))
    smoothed.append(stroke[-1])
    return smoothed


def resample(stroke, spacing):
    result = [stroke[0]]
    for (ax, ay), (bx, by) in zip(stroke, stroke[1:]):
        steps = max(1, math.ceil(math.hypot(bx - ax, by - ay) / spacing))
        result.extend((ax + (bx - ax) * step / steps, ay + (by - ay) * step / steps) for step in range(1, steps + 1))
    return result


def reorder(strokes, rng):
    strokes = [list(stroke) for stroke in strokes]
    if rng.random() < 0.08:
        index = rng.randrange(len(strokes))
        strokes[index].reverse()
    if len(strokes) > 1 and rng.random() < 0.08:
        index = rng.randrange(len(strokes) - 1)
        strokes[index], strokes[index + 1] = strokes[index + 1], strokes[index]
    if len(strokes) > 1 and rng.random() < 0.08:
        index = rng.randrange(len(strokes) - 1)
        strokes[index : index + 2] = [strokes[index] + strokes[index + 1]]
    return strokes


def distort(glyph, rng):
    xs = [x for stroke in glyph for x, _ in stroke]
    ys = [y for stroke in glyph for _, y in stroke]
    size = max(max(xs) - min(xs), max(ys) - min(ys)) or 1.0
    angle = rng.gauss(0, 0.08)
    shear = rng.gauss(0, 0.12)
    stretch_x, stretch_y = math.exp(rng.gauss(0, 0.12)), math.exp(rng.gauss(0, 0.12))
    cos, sin = math.cos(angle), math.sin(angle)
    smooth = rng.random() < 0.5

    def warp(x, y):
        x, y = (x + shear * -y) * stretch_x, y * stretch_y
        return x * cos - y * sin, x * sin + y * cos

    result = []
    for stroke in reorder(glyph, rng):
        shift_x, shift_y = rng.gauss(0, 0.035 * size), rng.gauss(0, 0.035 * size)
        points = [
            (x + rng.gauss(0, 0.025 * size) + shift_x, y + rng.gauss(0, 0.025 * size) + shift_y) for x, y in stroke
        ]
        if smooth:
            points = cut_corners(points)
        points = resample(points, SPACING * size)
        result.append([warp(x + rng.gauss(0, 0.006 * size), y + rng.gauss(0, 0.006 * size)) for x, y in points])
    return result


def line(label, strokes):
    placed = place(strokes)
    return label + "\t" + ";".join(" ".join("%d %d" % point for point in stroke) for stroke in placed)


def clamp(strokes):
    return [[(min(SIDE, max(0, x)), min(SIDE, max(0, y))) for x, y in stroke] for stroke in strokes]


def lines(split, per_label):
    glyphs = load_glyphs()
    rng = random.Random(SEEDS[split])
    return [line(label, distort(glyphs[label], rng)) for label in LABELS for _ in range(per_label)]
