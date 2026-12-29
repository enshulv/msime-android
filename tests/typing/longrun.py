import argparse
import json
import math
import random

import geometry
import model
import scenarios
import spelling
import touches

CHANGES = ("phone", "posture", "environment", "layout", "height", "person")
BAD = ("wrong_pick", "mash", "storm")
ENVIRONMENTS = {"still": (0.0, 1.0), "walking": (0.6, 1.5), "vehicle": (1.0, 2.0)}
LAYOUT_CHOICES = ("pinyin26", "nine", "shuangpin-xiaohe", "fourteen", "eighteen", "english26")
HEIGHTS = (0.85, 1.0, 1.15, 1.3)
PEOPLE = {"A": "平常", "B": "赶"}
BAD_SIZES = {"wrong_pick": (1, 3), "mash": (4, 15), "storm": (6, 30)}
START = dict(phone="reference", posture="两拇指", environment="still", layout="pinyin26", height=1.0, person="A")
SHORTEST_STRETCH = 40


def choices(geo, what):
    return {"phone": geo.phones, "posture": tuple(model.POSTURES), "environment": tuple(ENVIRONMENTS),
            "layout": LAYOUT_CHOICES, "height": HEIGHTS, "person": tuple(PEOPLE)}[what]


def schedule(geo, seed, keys, changes, bad, every):
    events = []
    for what in (*changes, *bad):
        rng = random.Random(f"{seed}/events/{what}")
        at, value = 0, START.get(what)
        while True:
            at += max(SHORTEST_STRETCH, round(rng.expovariate(1 / every)))
            if at >= keys:
                break
            if what in BAD:
                value = rng.randint(*BAD_SIZES[what])
            else:
                value = rng.choice([v for v in choices(geo, what) if v != value])
            events.append(dict(at=at, what=what, value=value))
    return sorted(events, key=lambda e: (e["at"], e["what"]))


def checked(geo, events):
    for event in events:
        at, what, value = event.get("at"), event.get("what"), event.get("value")
        if not isinstance(at, int) or at < 0:
            raise ValueError(f"事件的 at 要是不小于 0 的整数：{event}")
        if what in BAD:
            if not isinstance(value, int) or value < 1:
                raise ValueError(f"{what} 的 value 要是正整数：{event}")
        elif what not in CHANGES:
            raise ValueError(f"没有这种变化：{what}")
        elif value not in choices(geo, what):
            raise ValueError(f"{what} 没有这个取值：{value}")
    return sorted(events, key=lambda e: (e["at"], e["what"]))


class Person:
    def __init__(self, seed, name):
        self.identity = f"{seed}/person/{name}"
        rng = random.Random(self.identity)
        self.bias = rng.gauss(0, 0.5), rng.gauss(0, 0.5)
        self.looseness = math.exp(rng.gauss(0, 0.2))
        self.pace = PEOPLE[name]

    def key_bias(self, key):
        rng = random.Random(f"{self.identity}/{key}")
        return rng.gauss(0, 0.3), rng.gauss(0, 0.3)


def stray(rng, board, kind, at):
    letters = [rect for name, rect in board.keys.items() if not name.startswith("cand")]
    top, bottom = min(r[1] for r in letters), max(r[3] for r in letters)
    if kind == "storm":
        x, y = rng.uniform(0.3, board.screen - 0.3), rng.uniform(top - 20, bottom)
        major = rng.uniform(10, 25)
    else:
        x, y = rng.uniform(0.3, board.screen - 0.3), rng.uniform(top, bottom)
        major = rng.uniform(5, 9)
    hit = geometry.hit(board.keys, x, y)
    spot = geometry.center(board.keys[hit])
    offset = [x - spot[0], y - spot[1]]
    return dict(at=at, kind=kind, want=None, x=x, y=y, mm=offset, up=offset, hold=rng.uniform(30, 90), major=major,
                minor=major * rng.uniform(0.5, 0.9), orient=rng.uniform(0, 180), hit=hit)


def described(ctx, stroke, start):
    spot = ctx.board.targets(stroke["key"])
    wrong = stroke["injected"] == "extra"
    touch = dict(at=start + stroke["at"], kind="extra" if wrong else "typed", want=None if wrong else stroke["key"],
                 x=spot[0] + stroke["mm"][0], y=spot[1] + stroke["mm"][1], mm=stroke["mm"], up=stroke["up"],
                 hold=stroke["hold"], major=stroke["major"], minor=stroke["minor"], orient=stroke["orient"],
                 hit=stroke["hit"])
    if stroke["injected"] and not wrong:
        touch["injected"] = stroke["injected"]
    return touch


def generate(geo, seed=1, keys=5000, changes=(), bad=(), every=600, timeline=None, noise=None):
    if keys < 1:
        raise ValueError(f"keys 要大于 0：{keys}")
    if every < 1:
        raise ValueError(f"every 要大于 0：{every}")
    for what in changes:
        if what not in CHANGES:
            raise ValueError(f"没有这种变化：{what}（可选 {', '.join(CHANGES)}）")
    for what in bad:
        if what not in BAD:
            raise ValueError(f"没有这种坏习惯：{what}（可选 {', '.join(BAD)}）")
    noise = noise or model.NATURAL
    if timeline is None:
        events = schedule(geo, seed, keys, [c for c in CHANGES if c in changes], [b for b in BAD if b in bad], every)
    else:
        events = checked(geo, timeline)
    state, pending, people, boards, phrases = dict(START), list(events), {}, {}, {}
    contexts, cases, bursts, wrong_left = [], [], [], 0
    letters = touches.calibration_letters()
    count, clock, index = 0, 0.0, 0
    while count < keys:
        while pending and pending[0]["at"] <= count:
            event = pending.pop(0)
            what, value = event["what"], event["value"]
            if what == "wrong_pick":
                wrong_left += value
            elif what in BAD:
                bursts.append((what, value))
            else:
                state[what] = value
        keyboard = state["layout"]
        shape = spelling.layout_of(keyboard), state["phone"], state["height"]
        if shape not in boards:
            boards[shape] = model.board(geo, *shape)
        if keyboard not in phrases:
            phrases[keyboard] = scenarios.phrases(keyboard)
        person = people.setdefault(state["person"], Person(seed, state["person"]))
        rng = random.Random(f"{seed}/phrase/{index}")
        text, reading = rng.choice(phrases[keyboard])
        sequence = spelling.spell(keyboard, text, reading)
        jitter, slide = ENVIRONMENTS[state["environment"]]
        ctx = model.context(rng, geo, state["posture"], person.pace, letters, noise, board=boards[shape],
                            jitter_mm=jitter, slide_factor=slide, bias=person.bias, key_bias=person.key_bias)
        ctx.looseness, ctx.lean, ctx.drop = person.looseness, 0.0, model.DROP_MM
        touched, marks = [], []
        for kind, size in bursts:
            marks.append(kind)
            for _ in range(size):
                clock += rng.uniform(20, 120)
                touched.append(stray(rng, ctx.board, kind, clock))
        bursts = []
        clock += ctx.mean_interval * 1.5
        strokes, ghosts, errors = model.typed(rng, ctx, sequence)
        confirm = "cand2" if wrong_left else "space"
        last = model.press(rng, ctx, confirm, ctx.mean_interval)
        last["at"] = (strokes[-1]["at"] + strokes[-1]["hold"] if strokes else 0) + ctx.mean_interval
        strokes.append(last)
        model.finish(ctx, strokes, ghosts)
        touched += [described(ctx, stroke, clock) for stroke in strokes]
        for ghost in ghosts:
            x, y = ghost["screen"]
            spot = geometry.center(ctx.board.keys[ghost["hits"]])
            offset = [x - spot[0], y - spot[1]]
            touched.append(dict(at=clock + ghost["at"], kind=ghost["kind"], want=None, x=x, y=y, mm=offset,
                                up=offset, hold=ghost["hold"], major=ghost["major"], minor=ghost["minor"],
                                orient=ghost["orient"], hit=ghost["hits"]))
        touched.sort(key=lambda t: t["at"])
        clock += last["at"] + last["hold"]
        if state not in contexts:
            contexts.append(dict(state))
        one = dict(context=contexts.index(state), text=text, reading=reading, intent=sequence, touches=touched,
                   errors=errors)
        if marks:
            one["bad"] = marks
        if wrong_left:
            one["kept_wrong"] = True
            wrong_left -= 1
        cases.append(model.rounded(one))
        count += len(sequence)
        index += 1
    return dict(format=3, seed=seed, keys=keys, units="mm", noise=noise, events=events, contexts=contexts,
                cases=cases)


dump = touches.dump


def main(arguments=None):
    parser = argparse.ArgumentParser(description="长剧本：一个有固定偏向的人连打，途中换机型、姿势、布局")
    parser.add_argument("--out", required=True)
    parser.add_argument("--seed", type=int, default=1)
    parser.add_argument("--keys", type=int, default=5000, help="想按的键至少这么多")
    parser.add_argument("--changes", default="", help=f"逗号分隔或 all：{','.join(CHANGES)}")
    parser.add_argument("--bad", default="", help=f"逗号分隔或 all：{','.join(BAD)}")
    parser.add_argument("--every", type=int, default=600, help="同一种变化平均隔多少键来一次")
    parser.add_argument("--replay", help="用以前输出里记的事件时间线，不再按种子排")
    parser.add_argument("--noise", action="append", default=[], metavar="类=强度")
    parser.add_argument("--geometry", help="换一份键位几何数据")
    options = parser.parse_args(arguments)

    def listed(value, everything):
        return everything if value == "all" else tuple(v for v in value.split(",") if v)

    try:
        timeline = None
        if options.replay:
            with open(options.replay, encoding="utf-8") as source:
                timeline = json.load(source)["events"]
        doc = generate(geometry.load(options.geometry), options.seed, options.keys, listed(options.changes, CHANGES),
                       listed(options.bad, BAD), options.every, timeline, model.noise(options.noise))
    except ValueError as error:
        parser.error(str(error))
    with open(options.out, "w", encoding="utf-8", newline="\n") as out:
        out.write(dump(doc))
    print(f"{len(doc['cases'])} 句、{len(doc['events'])} 个事件写入 {options.out}")


if __name__ == "__main__":
    main()
