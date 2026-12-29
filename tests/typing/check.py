import argparse
import collections
import math
import random
import sys

import geometry
import model
import scenarios
import spelling
import touches

ROWS = 124


def shares(geo, posture, pace, repeat, broken):
    board = model.board(geo, "qwerty")
    letters = touches.calibration_letters()
    count = collections.Counter()
    for turn in range(repeat):
        for text, reading in scenarios.phrases("pinyin26")[:ROWS]:
            rng = random.Random(f"check/{posture}/{pace}/{turn}/{text}")
            noise = model.noise(["omit=0", "extra=0", "swap=0"]) if broken else model.NATURAL
            ctx = model.context(rng, geo, posture, pace, letters, noise, board=board)
            if broken:
                ctx.k = 1.0
            sequence = spelling.spell("pinyin26", text, reading)
            strokes, ghosts, errors = model.typed(rng, ctx, sequence)
            count["letters"] += len(sequence)
            count.update(errors)
            count.update(ghost["kind"] for ghost in ghosts)
            for stroke in strokes:
                if stroke["injected"] != "extra":
                    count["touches"] += 1
                    count["out"] += abs(stroke["mm"][0]) > geo.pitch[0] / 2 or abs(stroke["mm"][1]) > geo.pitch[1] / 2
    return count


def judged(posture, pace, count):
    grip, side = model.POSTURES[posture]
    tier, wrong = model.PACES[pace], []
    if not side:
        target = model.OUT_OF_KEY[grip][0] * tier.miss
        got = count["out"] / count["touches"]
        if abs(got - target) > max(0.008, 0.1 * target):
            wrong.append(f"{posture}-{pace} 框外 {got:.2%}，目标 {target:.2%}")
    for name, share in (("omit", model.OMIT_SHARE), ("extra", model.EXTRA_SHARE)):
        target = share * tier.errors
        got = count[name] / count["letters"]
        if abs(got - target) > max(0.15 * target, 4 * math.sqrt(target / count["letters"])):
            wrong.append(f"{posture}-{pace} {name} {got:.2%}，目标 {target:.2%}")
    if grip != "two" and (count["overlap"] or count["ghost_thumb"]):
        wrong.append(f"{posture}-{pace} 单指出现两指重叠或另一拇指")
    if grip not in ("right", "left") and count["ghost_palm"]:
        wrong.append(f"{posture}-{pace} 非单手拇指出现掌根")
    return wrong


def failures(geo, repeat=16, broken=False, report=None):
    wrong = []
    for posture in model.POSTURES:
        for pace in model.PACES:
            count = shares(geo, posture, pace, repeat, broken)
            wrong += judged(posture, pace, count)
            if report:
                report(posture, pace, count)
    return wrong


def show(posture, pace, count):
    cells = [f"{count['out'] / count['touches']:.2%}"]
    cells += [f"{count[name] / count['letters']:.2%}" for name in ("omit", "extra", "swap", "overlap", "slide")]
    ghosts = sum(count[kind] for kind in model.NOISE if kind.startswith("ghost"))
    print(f"{posture}-{pace}", *cells, f"{ghosts / count['letters']:.2%}", sep="\t")


def main(arguments=None):
    parser = argparse.ArgumentParser(description="大样本重生成，逐格比对目标；--broken 是反证，应当失败")
    parser.add_argument("--broken", action="store_true", help="不校准、不注入漏键多键颠倒")
    parser.add_argument("--repeat", type=int, default=16)
    parser.add_argument("--geometry", help="换一份键位几何数据")
    options = parser.parse_args(arguments)
    print("档", "框外", "漏键", "多键", "颠倒", "重叠", "滑动", "第二触点", sep="\t")
    wrong = failures(geometry.load(options.geometry), options.repeat, options.broken, show)
    print(f"\n不符 {len(wrong)} 项", *wrong[:12], sep="\n")
    sys.exit(1 if wrong else 0)


if __name__ == "__main__":
    main()
