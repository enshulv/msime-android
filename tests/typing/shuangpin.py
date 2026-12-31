import argparse
import functools
import hashlib
import os
import random
import re

import geometry
import kept
import keys
import model
import spelling
import touches

SETS = ("off-dev", "off-hold", "right", "scatter", "centre", "mixed")
WITHIN_THE_KEY = 0.45
INITIALS = ("zh", "ch", "sh", *spelling.INITIAL_LETTERS)
SETTLED = 0.3
PAST_THE_EDGE = 0.2
STEP = 0.01
SYLLABLES = os.path.join(spelling.REPO, "engine", "src", "syllable_data.inc")


def held_out(pinyin):
    return hashlib.sha256(pinyin.encode()).digest()[0] % 2 == 1


@functools.lru_cache(maxsize=None)
def syllables():
    with open(SYLLABLES, encoding="utf-8") as source:
        return frozenset(re.findall(r'"([a-z]+)"', source.read()))


@functools.lru_cache(maxsize=None)
def segment(pinyin, count):
    if count == 0:
        return () if not pinyin else None
    for length in range(min(6, len(pinyin)), 0, -1):
        if pinyin[:length] in syllables():
            rest = segment(pinyin[length:], count - 1)
            if rest is not None:
                return (pinyin[:length], *rest)
    return None


@functools.lru_cache(maxsize=None)
def abbreviated(pinyin, count):
    if count == 0:
        return () if not pinyin else None
    for length in range(min(6, len(pinyin)), 0, -1):
        piece = pinyin[:length]
        for whole in (True, False):
            if piece in (syllables() if whole else INITIALS):
                rest = abbreviated(pinyin[length:], count - 1)
                if rest is not None:
                    return ((piece, whole), *rest)
    return None


def code_of(pinyin, text, scheme, mixed=False):
    if mixed:
        pieces = abbreviated(pinyin, len(text))
    else:
        spaced = segment(pinyin, len(text))
        pieces = None if spaced is None else [(one, True) for one in spaced]
    if pieces is None:
        return None
    profile = spelling.shuangpin_profiles()[scheme]
    try:
        code = "".join(spelling.encode(piece, profile) if whole else profile["initials"].get(piece, piece)
                       for piece, whole in pieces)
    except ValueError:
        return None
    return code if all(key in keys.CENTERS for key in code) else None


def aimed(rng, code, spread):
    def off():
        return round(max(-WITHIN_THE_KEY, min(WITHIN_THE_KEY, rng.gauss(0, spread))), 3) if spread else 0.0

    return [dict(key=key, dx=off(), dy=off()) for key in code]


def settled(rng, deviation):
    return max(-SETTLED, min(SETTLED, rng.gauss(0, deviation)))


def centred(rng, code):
    return [dict(key=key, dx=round(settled(rng, 0.14), 3), dy=round(settled(rng, 0.14), 3)) for key in code]


def strayed_stroke(rng, meant):
    x, y = keys.CENTERS[meant]
    other = rng.choice([key for key in keys.CENTERS if keys.adjacent(meant, key)])
    ox, oy = keys.CENTERS[other]
    share = 0.0
    while keys.landed(x + (ox - x) * share, y + (oy - y) * share) == meant:
        share += STEP
    past = rng.uniform(0.005, PAST_THE_EDGE)
    length = ((ox - x) ** 2 + (oy - y) ** 2) ** 0.5
    share += past / length
    return dict(key=meant, dx=round((ox - x) * share, 3), dy=round((oy - y) * share + settled(rng, 0.08), 3))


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
    width, height = geo.pitch
    return [dict(key=stroke["key"], dx=round(max(-0.7, min(0.7, stroke["mm"][0] / width)), 3),
                 dy=round(max(-0.7, min(0.7, stroke["mm"][1] / height)), 3)) for stroke in strokes]


def generate(name, scheme, seed, repeat, spread):
    geo = geometry.load()
    board = model.board(geo, "qwerty")
    cases = []
    for turn in range(repeat):
        sentences = [(p.replace(" ", ""), t) for p, t in kept.mixed()] if name == "mixed" else kept.fully_typed()
        for pinyin, text in sentences:
            if name.startswith("off-") and held_out(pinyin) != (name == "off-hold"):
                continue
            code = code_of(pinyin, text, scheme, name == "mixed")
            if code is None:
                continue
            rng = random.Random(f"{seed}/{name}/{scheme}/{turn}/{pinyin}")
            if name.startswith("off-"):
                strokes = off_by_one(rng, code)
            elif name in ("centre", "mixed"):
                strokes = aimed(rng, code, spread if name == "mixed" else 0.0)
            elif name == "right":
                strokes = centred(rng, code)
            else:
                strokes = scattered(rng, geo, board, code)
            cases.append(dict(profile=name, pinyin=pinyin, text=text, strokes=strokes, errors=[]))
    index = list(spelling.shuangpin_profiles()).index(scheme)
    return dict(format=1, seed=seed, board="qwerty", shuangpin=index, key_mm=model.rounded(geo.pitch), cases=cases)


def main():
    parser = argparse.ArgumentParser(description="生成双拼的手指落点，交给 score.py 评分")
    parser.add_argument("set", choices=SETS)
    parser.add_argument("--scheme", default="xiaohe", choices=list(spelling.shuangpin_profiles()))
    parser.add_argument("--seed", type=int, default=1)
    parser.add_argument("--repeat", type=int, default=2)
    parser.add_argument("--spread", type=float, default=0.25, help="mixed 组落点的散布，单位键距")
    parser.add_argument("--out", required=True)
    options = parser.parse_args()
    with open(options.out, "w", encoding="utf-8", newline="\n") as target:
        target.write(touches.dump(generate(options.set, options.scheme, options.seed, options.repeat, options.spread)))


if __name__ == "__main__":
    main()
