import argparse
import concurrent.futures
import os
import random

import geometry
import model
import spelling
import touches

HERE = os.path.dirname(os.path.abspath(__file__))
GROUPS = ("basic", "ops", "injection")
dump = touches.dump

COUNTS = {
    "pinyin26": 120, "shuangpin-xiaohe": 60, "shuangpin-ziranma": 60, "nine": 60, "english26": 30, "wubi86": 40,
    "wubi98": 20, "wubixsj": 20, "fourteen": 20, "eighteen": 20, "zhuyin": 20, "romaji": 10, "jis": 10}
OTHER_SHUANGPIN_COUNT = 30
INJECTION_POSTURES = ("两拇指", "右手单拇指")
INJECTION_STRENGTHS = (1, 5)
INJECTION_COUNT = 30
UNSEEN_BY_THE_ENGINE = ("overlap", "slide")

OPERATIONS = {
    "选第二候选": "shi @cand2", "选第三候选": "ta @cand3", "打错退格": "nihap @del o @space",
    "上屏后删两字": "haode @space @del @del xingba @space",
    "切英文再切回": "wofa @space @lang email @space @lang geini @space",
    "逗号句号": "haode @space @， mingtianjian @space @。",
    "数字": "wozai @space @123 #3 #0 #2 @letters haochukou @space",
    "长句中途选词": "womenmingtian @cand2 qunali @space", "连打长句": "jintianxiabankeyiyiqiquchifanma @space",
    "连删重打": "wanshang @del @del @del @del shang @space", "问号": "zainali @space @？",
    "时间": "@123 #8 #: #3 #0 @letters daoma @space", "两次选词": "haizai @cand2 mang @cand2",
    "英文夹中文": "@lang ok @space @lang wozhidaole @space",
    "金额": "yigong @space @123 #1 #2 #8 @letters kuai @space", "回车发送": "dengxiajian @space @enter",
    "成对符号": "@（ beizhu @space @）",
}
TWENTY_SIX_KEY_MARKS = {"？": ("。", "long_press"), "（": ("k", "swipe_down"), "）": ("l", "swipe_down")}
NINE_KEY_DIGIT_MARKS = {"（": "(", "）": ")"}


def phrases(keyboard):
    language = spelling.language_of(keyboard)
    with open(os.path.join(HERE, f"phrases-{language}.tsv"), encoding="utf-8") as lines:
        rows = [tuple(line.rstrip("\n").split("\t")[:2]) for line in lines if "\t" in line]
    random.Random("phrases").shuffle(rows)
    if keyboard in spelling.WUBI:
        codes = spelling.wubi_codes(keyboard)
        rows = [row for row in rows if all(ch in codes for ch in row[0])]
    return rows


def count_of(keyboard, limit):
    count = COUNTS.get(keyboard, OTHER_SHUANGPIN_COUNT)
    return count if limit is None else min(count, limit)


def case(rng, geo, board, posture, pace, noise, sequence, **labels):
    ctx = model.context(rng, geo, posture, pace, touches.calibration_letters(), noise, board=board)
    strokes, ghosts, errors = model.typed(rng, ctx, sequence)
    model.finish(ctx, strokes, ghosts)
    return model.rounded(dict(labels, posture=posture, pace=pace, intent=sequence, strokes=strokes, ghosts=ghosts,
                              errors=errors))


def document(seed, keyboard, kind, noise, cases):
    return dict(format=2, seed=seed, keyboard=keyboard, kind=kind, units="mm", noise=noise, cases=cases)


def engine_document(geo, seed, keys, cases):
    flat = []
    for one in cases:
        strokes, errors, device_only = model.engine_case(geo, keys, one["strokes"], one["ghosts"], one["errors"])
        pinyin = one["reading"].replace(" ", "")
        flat.append(dict(profile=one["profile"], pinyin=pinyin, text=one["text"], strokes=strokes, errors=errors,
                         device_only=device_only))
    return dict(format=1, seed=seed, key_mm=model.rounded(geo.pitch), cases=flat)


def basic(geo, seed, keyboard, noise, limit):
    board = model.board(geo, spelling.layout_of(keyboard))
    rows = phrases(keyboard)[:count_of(keyboard, limit)]
    cases = []
    for posture in model.POSTURES:
        for pace in model.PACES:
            for text, reading in rows:
                rng = random.Random(f"{seed}/{keyboard}/{posture}/{pace}/{text}")
                cases.append(case(rng, geo, board, posture, pace, noise, spelling.spell(keyboard, text, reading),
                                  profile=f"{posture}-{pace}", text=text, reading=reading))
    return document(seed, keyboard, "basic", noise, cases)


def layout_of_page(page):
    return page if page in ("numbergrid", "numberpage") else spelling.layout_of(page)


def segments(geo, script, keyboard):
    pages = []
    page, scroll = keyboard, 0

    def add(key, kind=None, travel=0.0):
        if not pages or pages[-1][:2] != (page, scroll):
            pages.append((page, scroll, [], {}))
        if kind:
            pages[-1][3][len(pages[-1][2])] = (kind, travel)
        pages[-1][2].append(key)

    def press(key):
        nonlocal scroll
        items, visible, item = geo.column(layout_of_page(page))
        if key in items and not scroll <= items.index(key) < scroll + visible:
            target = min(max(0, items.index(key) - 1), len(items) - visible)
            add(items[scroll + visible - 1], "scroll", (target - scroll) * item)
            scroll = target
        add(key)

    def turn(to):
        nonlocal page, scroll
        page, scroll = to, 0

    for token in script.split():
        if token.startswith("@"):
            name = token[1:]
            if name == "letters":
                press("letters")
                turn(keyboard)
            elif name == "123":
                press("123")
                turn(geo.digits_page)
            elif keyboard == "nine" and name in NINE_KEY_DIGIT_MARKS:
                press("123")
                turn(geo.digits_page)
                press(NINE_KEY_DIGIT_MARKS[name])
                press("letters")
                turn(keyboard)
            elif keyboard != "nine" and name in TWENTY_SIX_KEY_MARKS:
                add(*TWENTY_SIX_KEY_MARKS[name])
            else:
                press(name)
        elif token.startswith("#"):
            press(token[1:])
        else:
            for c in token:
                add(spelling.NINE[c] if keyboard == "nine" else c)
    return pages


def operation(rng, geo, keyboard, posture, pace, noise, script):
    ctx = model.context(rng, geo, posture, pace, touches.calibration_letters(), noise)
    strokes, ghosts, errors, intent, start = [], [], [], [], 0.0
    for page, scroll, sequence, gestures in segments(geo, script, keyboard):
        ctx.board = model.board(geo, layout_of_page(page), scroll=scroll)
        played, ghosted, wrong = model.typed(rng, ctx, sequence, gestures)
        model.finish(ctx, played, ghosted)
        for stroke in played:
            stroke["at"] += start
            stroke["page"], stroke["scroll"] = page, scroll
        for ghost in ghosted:
            ghost["of"] += len(strokes)
            ghost["at"] += start
            ghost["page"], ghost["scroll"] = page, scroll
        strokes += played
        ghosts += ghosted
        errors += wrong
        intent += [f"{page}:{key}" for key in sequence]
        if played:
            start = played[-1]["at"] + played[-1]["hold"] + ctx.mean_interval * 1.5
    return strokes, ghosts, errors, intent


def operations(geo, seed, keyboard, noise, limit):
    cases = []
    for posture in model.POSTURES:
        for pace in model.PACES:
            for name, script in list(OPERATIONS.items())[:limit]:
                rng = random.Random(f"{seed}/ops/{keyboard}/{posture}/{pace}/{name}")
                strokes, ghosts, errors, intent = operation(rng, geo, keyboard, posture, pace, noise, script)
                cases.append(model.rounded(dict(
                    profile=f"{posture}-{pace}", posture=posture, pace=pace, operation=name, script=script,
                    intent=intent, strokes=strokes, ghosts=ghosts, errors=errors)))
    return document(seed, keyboard, "ops", noise, cases)


def injected(geo, seed, keyboard, levels, limit, postures=INJECTION_POSTURES):
    board = model.board(geo, spelling.layout_of(keyboard))
    rows = phrases(keyboard)[:INJECTION_COUNT if limit is None else limit]
    cases = []
    for label, noise in levels:
        for posture in postures:
            for text, reading in rows:
                rng = random.Random(f"{seed}/injection/{keyboard}/{label}/{posture}/{text}")
                cases.append(case(rng, geo, board, posture, "平常", noise, spelling.spell(keyboard, text, reading),
                                  profile=f"{posture}-{label}", text=text, reading=reading))
    return document(seed, keyboard, "injection", dict(levels), cases)


def isolated(geo, seed, kind, strength, keyboard="pinyin26", limit=None, postures=INJECTION_POSTURES):
    noise = model.noise([f"{kind}={strength}"], model.QUIET)
    return injected(geo, seed, keyboard, [(f"{kind}x{strength}", noise)], limit, postures)


def injections(geo, seed, items, limit, kind):
    if kind == "extreme":
        levels = [("全开", model.noise(["all=5", "scatter=2"]))]
    else:
        scale = model.noise(items, dict.fromkeys(model.NOISE, 1.0))[kind]
        levels = [(f"{kind}x{s}", model.noise([f"{kind}={s * scale}"], model.QUIET)) for s in INJECTION_STRENGTHS]
    return injected(geo, seed, "pinyin26", levels, limit)


def tasks(geo, seed, groups, wanted, items, limit):
    noise = model.noise(items)
    if "basic" in groups:
        for keyboard in wanted:
            yield keyboard, basic, (geo, seed, keyboard, noise, limit)
    if "ops" in groups:
        for keyboard in ("pinyin26", "nine"):
            if keyboard in wanted:
                yield f"ops-{keyboard}", operations, (geo, seed, keyboard, noise, limit)
    if "injection" in groups and "pinyin26" in wanted:
        for kind in (*(k for k in model.NOISE if k != "scatter"), "extreme"):
            yield f"injection-{kind}", injections, (geo, seed, items, limit, kind)


def generate(geo, seed=1, groups=GROUPS, keyboards=None, items=(), limit=None, jobs=1):
    if limit is not None and limit < 1:
        raise ValueError(f"limit 要大于 0：{limit}")
    for group in groups:
        if group not in GROUPS:
            raise ValueError(f"没有这组场景：{group}（可选 {', '.join(GROUPS)}）")
    for keyboard in keyboards or ():
        spelling.known(keyboard)
    planned = list(tasks(geo, seed, groups, keyboards or list(spelling.KEYBOARDS), items, limit))
    if jobs > 1:
        with concurrent.futures.ProcessPoolExecutor(jobs) as pool:
            futures = [pool.submit(build, *arguments) for _, build, arguments in planned]
            built = [future.result() for future in futures]
    else:
        built = [build(*arguments) for _, build, arguments in planned]
    documents = {}
    for (name, _, _), doc in zip(planned, built):
        documents[name] = doc
        kind = name.removeprefix("injection-")
        if name == "pinyin26" or kind != name and kind not in UNSEEN_BY_THE_ENGINE:
            documents[f"engine-{name}"] = engine_document(geo, seed, geo.keys("qwerty"), doc["cases"])
    return documents


def main(arguments=None):
    parser = argparse.ArgumentParser(description="生成一套场景：基本、操作、注入")
    parser.add_argument("--out", required=True, help="输出目录")
    parser.add_argument("--seed", type=int, default=1)
    parser.add_argument("--group", action="append", choices=GROUPS, help="只生成这组，可重复")
    parser.add_argument("--keyboard", action="append", help="只生成这个键盘，可重复")
    parser.add_argument("--noise", action="append", default=[], metavar="类=强度", help="调某类注入，0 是关")
    parser.add_argument("--limit", type=int, help="每个组合只用前几句")
    parser.add_argument("--geometry", help="换一份键位几何数据")
    parser.add_argument("--jobs", type=int, default=min(8, os.cpu_count() or 1), help="几个进程同时生成，结果相同")
    options = parser.parse_args(arguments)
    try:
        documents = generate(geometry.load(options.geometry), options.seed, options.group or GROUPS,
                             options.keyboard, options.noise, options.limit, options.jobs)
    except ValueError as error:
        parser.error(str(error))
    os.makedirs(options.out, exist_ok=True)
    for name, doc in documents.items():
        with open(os.path.join(options.out, f"{name}.json"), "w", encoding="utf-8", newline="\n") as out:
            out.write(dump(doc))
        print(f"{name}\t{len(doc['cases'])} 例")


if __name__ == "__main__":
    main()
