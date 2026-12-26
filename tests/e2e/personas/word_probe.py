#!/usr/bin/env python3
"""用引擎和随包词库核对画像素材：每个词打完后排第几。不需要设备。

    cmake -S engine -B build/engine && cmake --build build/engine --parallel
    g++ -std=c++17 -O2 -Iengine/include tests/e2e/personas/word_probe.cpp build/engine/libmsime_engine.a \
        -lpthread -o build/word_probe
    python3 tests/e2e/personas/word_probe.py build/word_probe app/src/main/assets/dict

排第 1 之外的词在画像里要靠翻页选；选不出（0）的要改素材。日文词库不随包，日文素材不在这里核。
用的是引擎默认设置。
"""
import subprocess
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path[:0] = [str(HERE.parent), str(HERE)]

import persona_run  # noqa: E402
import plan  # noqa: E402

DACHEN = dict(zip("ㄅㄉˇˋㄓˊ˙ㄚㄞㄢㄦㄆㄊㄍㄐㄔㄗㄧㄛㄟㄣㄇㄋㄎㄑㄕㄘㄨㄜㄠㄤㄈㄌㄏㄒㄖㄙㄩㄝㄡㄥ␠",
                  "1234567890-qwertyuiopasdfghjkl;zxcvbnm,./ "))
# 画像名 -> 引擎的方案号
PERSONAS = {"quanpin_chat": 0, "heavy_user": 1, "nine_one_hand": 2, "wubi_short": 3, "zhuyin_short": 4}


def rows():
    out = {}
    for name, scheme in PERSONAS.items():
        profile, messages = persona_run.load_persona(name)
        for token in (t for m in messages for t in m.tokens if t.kind == "chinese"):
            keys = plan.encode(token, profile.get("scheme", "quanpin"))
            if scheme == 4:
                keys = "".join(DACHEN[c] for c in keys)
            out[(scheme, keys, token.text)] = name
    return out


def main():
    probe, dictionary = sys.argv[1:]
    wanted = rows()
    text = "".join(f"{scheme}\t{keys}\t{word}\n" for scheme, keys, word in wanted)
    result = subprocess.run([probe, dictionary], input=text.encode(), stdout=subprocess.PIPE, check=True)
    counts = {}
    for line in result.stdout.decode().splitlines():
        scheme, keys, word, rank, shown = line.split("\t")
        name = wanted[(int(scheme), keys, word)]
        total = counts.setdefault(name, [0, 0, 0])
        total[0] += 1
        if rank not in ("1", "-1"):
            total[2 if rank == "0" else 1] += 1
            print(f"{name}\t{keys}\t{word}\t{rank}\t{shown}")
    for name, (words, later, missing) in counts.items():
        print(f"SUMMARY {name}: {words} words, {later} not first, {missing} not offered")


if __name__ == "__main__":
    main()
