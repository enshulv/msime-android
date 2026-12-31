import argparse
import hashlib
import os
import random

import geometry
import kept
import keys
import model
import spelling
import touches

SETS = ("off-dev", "off-hold", "right", "scatter", "centre", "mixed")
WITHIN_THE_KEY = 0.45
ORTHOGONAL = ((1, 0), (-1, 0), (0, 1), (0, -1))
SETTLED = 0.3
PAST_THE_EDGE = 0.2


def held_out(pinyin):
    return hashlib.sha256(pinyin.encode()).digest()[0] % 2 == 1


def digits(pinyin):
    return "".join(spelling.NINE[letter] for letter in pinyin)


def settled(rng, deviation):
    return round(max(-SETTLED, min(SETTLED, rng.gauss(0, deviation))), 3)


def centred(rng, code):
    return [dict(key=digit, dx=settled(rng, 0.14), dy=settled(rng, 0.14)) for digit in code]


def beside(digit):
    x, y = keys.NINE_CENTERS[digit]
    return [(step, other) for step in ORTHOGONAL for other, at in keys.NINE_CENTERS.items()
            if at == (x + step[0], y + step[1])]


def strayed_stroke(rng, meant):
    (sx, sy), pressed = rng.choice(beside(meant))
    across = 0.5 + rng.uniform(0.005, PAST_THE_EDGE)
    along = settled(rng, 0.12)
    dx, dy = (sx * across, along) if sx else (along, sy * across)
    return dict(key=meant, dx=round(dx, 3), dy=round(dy, 3))


def off_by_one(rng, code):
    strokes = centred(rng, code)
    at = rng.randrange(len(code))
    strokes[at] = strayed_stroke(rng, code[at])
    return strokes


def scattered(rng, geo, board, code):
    noise = model.noise(["all=0", "scatter=1"])
    pressed = model.context(rng, geo, "right", "平常", touches.calibration_letters(), noise, board=board,
                            extra_targets=set(code))
    strokes, _, _ = model.typed(rng, pressed, list(code))
    return [dict(key=stroke["key"], dx=round(max(-0.7, min(0.7, stroke["mm"][0] / pitch(geo)[0])), 3),
                 dy=round(max(-0.7, min(0.7, stroke["mm"][1] / pitch(geo)[1])), 3)) for stroke in strokes]


def pitch(geo):
    placed = geo.keys("nine")
    two, three, five = (geometry.center(placed[name]) for name in ("2", "3", "5"))
    return three[0] - two[0], five[1] - two[1]


def aimed(rng, code, spread):
    def off():
        return round(max(-WITHIN_THE_KEY, min(WITHIN_THE_KEY, rng.gauss(0, spread))), 3) if spread else 0.0

    return [dict(key=digit, dx=off(), dy=off()) for digit in code]


def generate(name, seed, repeat, spread):
    geo = geometry.load()
    board = model.board(geo, "nine")
    cases = []
    for turn in range(repeat):
        sentences = [(p.replace(" ", ""), t) for p, t in kept.mixed()] if name == "mixed" else kept.fully_typed()
        for pinyin, text in sentences:
            if name.startswith("off-") and held_out(pinyin) != (name == "off-hold"):
                continue
            rng = random.Random(f"{seed}/{name}/{turn}/{pinyin}")
            code = digits(pinyin)
            if name.startswith("off-"):
                strokes = off_by_one(rng, code)
            elif name in ("centre", "mixed"):
                strokes = aimed(rng, code, spread if name == "mixed" else 0.0)
            elif name == "right":
                strokes = centred(rng, code)
            else:
                strokes = scattered(rng, geo, board, code)
            cases.append(dict(profile=name, pinyin=pinyin, text=text, strokes=strokes, errors=[]))
    return dict(format=1, seed=seed, board="nine", key_mm=model.rounded(pitch(geo)), cases=cases)


def main():
    parser = argparse.ArgumentParser(description="生成九宫格的手指落点，交给 score.py 评分")
    parser.add_argument("set", choices=SETS)
    parser.add_argument("--seed", type=int, default=1)
    parser.add_argument("--repeat", type=int, default=2)
    parser.add_argument("--spread", type=float, default=0.25, help="mixed 组落点的散布，单位键距")
    parser.add_argument("--out", required=True)
    options = parser.parse_args()
    with open(options.out, "w", encoding="utf-8", newline="\n") as target:
        target.write(touches.dump(generate(options.set, options.seed, options.repeat, options.spread)))


if __name__ == "__main__":
    main()
