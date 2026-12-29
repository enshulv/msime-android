import argparse
import functools
import json
import os
import random
from dataclasses import asdict, dataclass

import geometry
import model

HERE = os.path.dirname(os.path.abspath(__file__))
SENTENCES = os.path.join(HERE, "sentences.tsv")
GRIPS = {"index": "index", "thumb": "right", "thumbs": "two"}


@dataclass(frozen=True)
class Profile:
    name: str
    finger: str
    contact: str
    pace: str


PROFILES = (
    Profile("稳", "thumb", "medium", "稳"),
    Profile("平常", "thumb", "medium", "平常"),
    Profile("赶", "thumb", "medium", "赶"),
    Profile("大接触面", "thumb", "large", "平常"),
    Profile("双拇指", "thumbs", "medium", "平常"),
)
NATURAL = model.noise(["ghost_pad=0", "ghost_palm=0", "ghost_thumb=0", "ghost_brush=0"])
ERRORS = ("extra", "omit", "swap", "neighbor", "ghost")


def load_sentences(path=SENTENCES):
    with open(path, encoding="utf-8") as lines:
        return [tuple(line.rstrip("\n").split("\t")[:2]) for line in lines if "\t" in line]


@functools.lru_cache(maxsize=1)
def calibration_letters():
    return "".join(pinyin for pinyin, _ in load_sentences())


def typed(rng, geo, pinyin, text, profile, noise):
    board = model.board(geo, "qwerty")
    ctx = model.context(rng, geo, GRIPS[profile.finger], profile.pace, calibration_letters(), noise,
                        profile.contact, board=board, extra_targets={k for k in board.keys if model.is_letter(k)})
    strokes, ghosts, errors = model.typed(rng, ctx, list(pinyin))
    model.finish(ctx, strokes, ghosts)
    flat, kinds, _ = model.engine_case(geo, board.keys, strokes, ghosts, errors)
    return dict(profile=profile.name, pinyin=pinyin, text=text, strokes=flat, errors=kinds)


def generate(sentences, seed, profiles=PROFILES, repeat=1, noise=NATURAL, geo=None):
    geo = geo or geometry.load()
    cases = []
    for profile in profiles:
        for turn in range(repeat):
            for at, (pinyin, text) in enumerate(sentences):
                rng = random.Random(f"{seed}/{profile.finger}/{profile.contact}/{profile.pace}/{turn}/{at}")
                cases.append(typed(rng, geo, pinyin, text, profile, noise))
    return dict(format=1, seed=seed, key_mm=model.rounded(geo.pitch), profiles=[asdict(p) for p in profiles],
                cases=cases)


def only(doc, kind):
    return dict(doc, cases=[case for case in doc["cases"] if set(case["errors"]) == {kind}])


def dump(doc):
    def line(value):
        return json.dumps(value, ensure_ascii=False, sort_keys=True, separators=(",", ":"))

    head = {name: value for name, value in doc.items() if name != "cases"}
    return line(head)[:-1] + ',"cases":[\n' + ",\n".join(line(case) for case in doc["cases"]) + "\n]}\n"


def main(arguments=None):
    parser = argparse.ArgumentParser(description="从题目生成手指落点")
    parser.add_argument("--out", required=True)
    parser.add_argument("--seed", type=int, default=1)
    parser.add_argument("--sentences", default=SENTENCES, help="每行：拼音、制表符、想要的字")
    parser.add_argument("--repeat", type=int, default=1, help="每句生成几份不同的落点")
    parser.add_argument("--finger", choices=GRIPS)
    parser.add_argument("--contact", choices=model.CONTACTS)
    parser.add_argument("--pace", choices=model.PACES)
    parser.add_argument("--only", choices=ERRORS, help="只留下注入的错误恰好是这一种的句子")
    parser.add_argument("--noise", action="append", default=[], metavar="类=强度", help="调某类注入，0 是关")
    parser.add_argument("--geometry", help="换一份键位几何数据")
    options = parser.parse_args(arguments)
    profiles = PROFILES
    if options.finger or options.contact or options.pace:
        finger, contact, pace = options.finger or "thumb", options.contact or "medium", options.pace or "平常"
        profiles = [Profile(f"{finger}-{contact}-{pace}", finger, contact, pace)]
    try:
        doc = generate(load_sentences(options.sentences), options.seed, profiles, options.repeat,
                       model.noise(options.noise, NATURAL), geometry.load(options.geometry))
    except ValueError as error:
        parser.error(str(error))
    if options.only:
        doc = only(doc, options.only)
    with open(options.out, "w", encoding="utf-8", newline="\n") as out:
        out.write(dump(doc))
    print(f"{len(doc['cases'])} 句写入 {options.out}")


if __name__ == "__main__":
    main()
