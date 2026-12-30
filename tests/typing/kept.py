import argparse
import concurrent.futures
import os
import random
import sys

import score
import touches

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = score.REPO
SPREADS = (0.0, 0.15, 0.30, 0.36)
KEY_MM = [1, 1.5]
FULLY_TYPED = ("sentences.tsv", "phrases-zh.tsv")
MIXED = "mixed.tsv"


def fully_typed():
    found = {}
    for name in FULLY_TYPED:
        for pinyin, text in touches.load_sentences(os.path.join(HERE, name)):
            columns = (pinyin, text)
            if not pinyin.isascii():
                columns = (text, pinyin)
            found.setdefault(columns[0].replace(" ", ""), columns[1])
    return list(found.items())


def mixed():
    return touches.load_sentences(os.path.join(HERE, MIXED))


def struck(sentences, spread):
    rng = random.Random(f"kept/{spread}")

    def off(limit):
        return round(max(-limit, min(limit, rng.gauss(0, spread))), 3) if spread else 0.0

    cases = [dict(pinyin=pinyin, text=text, strokes=[dict(key=key, dx=off(0.45), dy=off(0.4)) for key in pinyin])
             for pinyin, text in sentences]
    return dict(key_mm=KEY_MM, cases=cases)


def first_choices(harness, assets, doc, jobs):
    dictionaries = os.path.join(assets, "dict")

    def answered(cases):
        return score.run(harness, dict(doc, cases=cases), os.path.join(dictionaries, "pinyin.msd"),
                         os.path.join(dictionaries, "english.msd"), os.path.join(assets, "model", "sc.lm"), True)

    size = max(1, -(-len(doc["cases"]) // jobs))
    chunks = [doc["cases"][at:at + size] for at in range(0, len(doc["cases"]), size)]
    with concurrent.futures.ThreadPoolExecutor(jobs) as pool:
        results = [result for chunk in pool.map(answered, chunks) for result in chunk]
    return [result["top"][0] if result["top"] else "" for result in results]


def main():
    parser = argparse.ArgumentParser(
        description="混打简拼和整句打全的句子，改动前后在每一份词库上各比一次，由对变错的逐句列出")
    parser.add_argument("--before", required=True, help="改动前的源码树")
    parser.add_argument("--assets", action="append", required=True,
                        help="带 dict/ 与 model/sc.lm 的 assets 目录；发行用的每一份词库给一次")
    parser.add_argument("--one-dictionary", action="store_true", help="只有一份词库可比时显式放行")
    parser.add_argument("--jobs", type=int, default=min(4, os.cpu_count() or 1))
    options = parser.parse_args()
    if len(options.assets) < 2 and not options.one_dictionary:
        parser.error("只给了一份词库。随包词库与发行词库的结果会不同，--assets 要给两次")
    harnesses = [score.build(repo, options.jobs) for repo in (options.before, REPO)]
    lost_in_all = 0
    for assets in options.assets:
        print(assets)
        for name, sentences in (("混打", mixed()), ("打全", fully_typed())):
            for spread in SPREADS:
                doc = struck(sentences, spread)
                before, after = (first_choices(harness, assets, doc, options.jobs) for harness in harnesses)
                wanted = [case["text"] for case in doc["cases"]]
                lost = [(case["pinyin"], old, new) for case, old, new in zip(doc["cases"], before, after)
                        if old == case["text"] and new != case["text"]]
                lost_in_all += len(lost)
                right = [sum(got == text for got, text in zip(choices, wanted)) for choices in (before, after)]
                print(f"  {name} 散布 {spread:.2f}: {len(wanted)} 句，首选对 {right[0]} -> {right[1]}，由对变错 {len(lost)}")
                for pinyin, old, new in lost:
                    print(f"    {pinyin}  {old} -> {new}")
    sys.exit(1 if lost_in_all else 0)


if __name__ == "__main__":
    main()
