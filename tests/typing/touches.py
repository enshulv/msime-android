import argparse
import json
import math
import os
import random
from dataclasses import asdict, dataclass

import keys

KEY_MM = (6.5, 9.7)
SENTENCES = os.path.join(os.path.dirname(os.path.abspath(__file__)), "sentences.tsv")


@dataclass(frozen=True)
class Profile:
    name: str
    finger: str
    contact: str
    pace: str


@dataclass(frozen=True)
class Finger:
    spread_mm: tuple
    out_of_key: float
    out_of_key_sd: float
    lean_left: float
    lean_right: float


@dataclass(frozen=True)
class Contact:
    diameter_mm: float
    spread: float
    extra: float


@dataclass(frozen=True)
class Pace:
    out_of_key: float
    gap_ms: float
    errors: float


FINGERS = {
    "index": Finger((1.24, 1.12), 0.0792, 0.058, 0.05, 0.0),
    "thumb": Finger((1.35, 1.18), 0.0659, 0.037, 0.05, 0.0),
    "thumbs": Finger((1.35, 1.18), 0.1069, 0.074, -0.05, 0.05),
}
CONTACTS = {"small": Contact(7.0, 0.92, 0.6), "medium": Contact(9.0, 1.0, 1.0), "large": Contact(11.0, 1.15, 1.8)}
PACES = {"稳": Pace(0.4, 160, 0.4), "平常": Pace(1.0, 95, 1.0), "赶": Pace(2.0, 45, 1.6)}
PROFILES = (
    Profile("稳", "thumb", "medium", "稳"),
    Profile("平常", "thumb", "medium", "平常"),
    Profile("赶", "thumb", "medium", "赶"),
    Profile("大接触面", "thumb", "large", "平常"),
    Profile("双拇指", "thumbs", "medium", "平常"),
)

BELOW_CENTER = 0.08
SHIFT_MM_PER_MM_OF_CONTACT = (0.1, 0.2)
LEAN_SD = 0.05
EXTRA_SHARE, OMIT_SHARE, SWAP_SHARE = 0.0097, 0.0094, 0.0008
ERRORS = ("extra", "omit", "swap")


def load_sentences(path=SENTENCES):
    with open(path, encoding="utf-8") as lines:
        return [tuple(line.rstrip("\n").split("\t")[:2]) for line in lines if "\t" in line]


def box_miss(spread_x, spread_y, shift_x, shift_y):
    def inside(spread, shift):
        def cdf(value):
            return 0.5 * (1 + math.erf(value / (spread * math.sqrt(2))))
        return cdf(0.5 - shift) - cdf(-0.5 - shift)
    return 1 - inside(spread_x, shift_x) * inside(spread_y, shift_y)


def looseness(finger, share):
    sigma = [mm / key for mm, key in zip(finger.spread_mm, KEY_MM)]
    low, high = 1.0, 12.0
    for _ in range(40):
        middle = (low + high) / 2
        if box_miss(sigma[0] * middle, sigma[1] * middle, abs(finger.lean_left), BELOW_CENTER) < share:
            low = middle
        else:
            high = middle
    return sigma[0] * low, sigma[1] * low


def person_share(rng, finger, pace):
    mean = finger.out_of_key * pace.out_of_key
    deviation = finger.out_of_key_sd * pace.out_of_key
    variance = math.log(1 + (deviation / mean) ** 2)
    return min(0.6, rng.lognormvariate(math.log(mean) - variance / 2, math.sqrt(variance)))


def touch(rng, key, profile, spread, lean):
    finger, contact, pace = FINGERS[profile.finger], CONTACTS[profile.contact], PACES[profile.pace]
    side = keys.hand(key)
    wider = contact.diameter_mm - CONTACTS["medium"].diameter_mm
    shift_x = wider * SHIFT_MM_PER_MM_OF_CONTACT[0] / KEY_MM[0] * (side if profile.finger == "thumbs" else 1)
    shift_y = wider * SHIFT_MM_PER_MM_OF_CONTACT[1] / KEY_MM[1]
    hand_lean = finger.lean_left if side < 0 else finger.lean_right
    drift = rng.choices((rng.uniform(0, 4), rng.uniform(4, 10), rng.uniform(14, 20)), (85, 13, 2))[0]
    return dict(
        key=key,
        dx=round(rng.gauss(lean + hand_lean + shift_x, spread[0] * contact.spread), 3),
        dy=round(rng.gauss(BELOW_CENTER + shift_y, spread[1] * contact.spread), 3),
        hold=round(max(35, rng.gauss(75, 20))),
        gap=round(max(-40, rng.gauss(pace.gap_ms, 45))),
        drift=round(drift, 1),
        angle=round(rng.uniform(60, 120) if drift > 10 else rng.uniform(0, 360)),
        injected=None,
    )


def chances(share, weights):
    total = sum(weights)
    return [share * len(weights) * weight / total for weight in weights] if total else []


def swap(rng, strokes, meant, profile):
    eligible = [at for at in range(len(meant) - 1)
                if meant[at] != meant[at + 1] and keys.hand(meant[at]) != keys.hand(meant[at + 1])]
    if not eligible:
        return
    chance = SWAP_SHARE * PACES[profile.pace].errors * len(meant) / len(eligible)
    done = -1
    for at in eligible:
        if rng.random() < chance and at > done:
            strokes[at], strokes[at + 1] = strokes[at + 1], strokes[at]
            strokes[at]["injected"] = strokes[at + 1]["injected"] = "swap"
            done = at + 1


def omit(rng, strokes, profile):
    weights = []
    for at, stroke in enumerate(strokes):
        repeated = at > 0 and strokes[at - 1]["key"] == stroke["key"]
        rushed = stroke["gap"] < PACES[profile.pace].gap_ms - 30
        weights.append(1 + 2 * repeated + 2 * rushed)
    kept = []
    for stroke, chance in zip(strokes, chances(OMIT_SHARE * PACES[profile.pace].errors, weights)):
        if stroke["injected"] or rng.random() >= chance:
            kept.append(stroke)
    return kept, len(strokes) - len(kept)


def pressed_neighbour(stroke, radius):
    cx, cy = keys.CENTERS[stroke["key"]]
    x, y = cx + stroke["dx"], cy + stroke["dy"]
    near = [c for c in keys.CENTERS if keys.adjacent(c, stroke["key"]) and keys.outside(c, x, y) < radius]
    return min(near, key=lambda c: keys.outside(c, x, y), default=None)


def extra(rng, strokes, profile):
    contact = CONTACTS[profile.contact]
    radius = contact.diameter_mm / 2 / KEY_MM[0]
    neighbours = [pressed_neighbour(stroke, radius) for stroke in strokes]
    weights = [1 + 3 * (near is not None) + (at > 0 and strokes[at - 1]["key"] == stroke["key"])
               for at, (stroke, near) in enumerate(zip(strokes, neighbours))]
    share = EXTRA_SHARE * contact.extra * PACES[profile.pace].errors
    played = []
    for stroke, near, chance in zip(strokes, neighbours, chances(share, weights)):
        played.append(stroke)
        if not stroke["injected"] and rng.random() < chance:
            key = near or stroke["key"]
            dx = keys.CENTERS[stroke["key"]][0] + stroke["dx"] - keys.CENTERS[key][0]
            dy = keys.CENTERS[stroke["key"]][1] + stroke["dy"] - keys.CENTERS[key][1]
            played.append(dict(stroke, key=key, dx=round(dx + rng.gauss(0, 0.08), 3),
                               dy=round(dy + rng.gauss(0, 0.05), 3), gap=round(rng.uniform(-10, 25)),
                               injected="extra"))
    return played


def typed(rng, pinyin, text, profile):
    finger = FINGERS[profile.finger]
    spread = looseness(finger, person_share(rng, finger, PACES[profile.pace]))
    lean = rng.gauss(0, LEAN_SD)
    strokes = [touch(rng, key, profile, spread, lean) for key in pinyin]
    swap(rng, strokes, pinyin, profile)
    strokes, omitted = omit(rng, strokes, profile)
    strokes = extra(rng, strokes, profile)
    injected = [s["injected"] for s in strokes]
    errors = ["omit"] * omitted + ["extra"] * injected.count("extra") + ["swap"] * (injected.count("swap") // 2)
    return dict(profile=profile.name, pinyin=pinyin, text=text, strokes=strokes, errors=errors)


def generate(sentences, seed, profiles=PROFILES, repeat=1):
    cases = []
    for profile in profiles:
        for turn in range(repeat):
            for at, (pinyin, text) in enumerate(sentences):
                rng = random.Random(f"{seed}/{profile.finger}/{profile.contact}/{profile.pace}/{turn}/{at}")
                cases.append(typed(rng, pinyin, text, profile))
    return dict(format=1, seed=seed, key_mm=list(KEY_MM), profiles=[asdict(p) for p in profiles], cases=cases)


def only(doc, kind):
    return dict(doc, cases=[case for case in doc["cases"] if set(case["errors"]) == {kind}])


def dump(doc):
    def line(value):
        return json.dumps(value, ensure_ascii=False, sort_keys=True, separators=(",", ":"))

    head = {name: value for name, value in doc.items() if name != "cases"}
    return line(head)[:-1] + ',"cases":[\n' + ",\n".join(line(case) for case in doc["cases"]) + "\n]}\n"


def main():
    parser = argparse.ArgumentParser(description="从题目生成手指落点")
    parser.add_argument("--out", required=True)
    parser.add_argument("--seed", type=int, default=1)
    parser.add_argument("--sentences", default=SENTENCES, help="每行：拼音、制表符、想要的字")
    parser.add_argument("--repeat", type=int, default=1, help="每句生成几份不同的落点")
    parser.add_argument("--finger", choices=FINGERS)
    parser.add_argument("--contact", choices=CONTACTS)
    parser.add_argument("--pace", choices=PACES)
    parser.add_argument("--only", choices=ERRORS, help="只留下注入的错误恰好是这一种的句子")
    options = parser.parse_args()
    profiles = PROFILES
    if options.finger or options.contact or options.pace:
        finger, contact, pace = options.finger or "thumb", options.contact or "medium", options.pace or "平常"
        profiles = [Profile(f"{finger}-{contact}-{pace}", finger, contact, pace)]
    doc = generate(load_sentences(options.sentences), options.seed, profiles, options.repeat)
    if options.only:
        doc = only(doc, options.only)
    with open(options.out, "w", encoding="utf-8", newline="\n") as out:
        out.write(dump(doc))
    print(f"{len(doc['cases'])} 句写入 {options.out}")


if __name__ == "__main__":
    main()
