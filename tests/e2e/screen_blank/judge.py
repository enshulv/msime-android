"""汇总各台的 cycles.jsonl，按跑之前写好的判法下结论。用法：judge.py <产物目录>

分母是点亮后锁屏确实收掉的次数。主判据只看安卓 14（转译与原生合并）的「空白」数，新版与另两种比单侧
Fisher p：
  新版明显偏高：新版空白至少 3 次，且对旧版、对系统键盘的 p 都小于 0.05 → 是我们的问题，要修；
  三种相近：旧版、系统键盘都出现过空白，且新版对它们的 p 都不小于 0.05 → 系统行为，恢复办法写进常见问题；
  其余（新版空白不足 3 次、某一种没出现、某一种不足 300 次）→ 分不出，不下结论。
"""
import collections
import json
import sys
from math import comb
from pathlib import Path

NEEDED = 300


def fisher_greater(a, n, b, m):
    """a/n 高于 b/m 的单侧 p。"""
    total, hits = n + m, a + b
    return sum(comb(n, x) * comb(m, hits - x) for x in range(a, min(n, hits) + 1) if hits - x <= m) / comb(total, hits)


def main(root):
    tally = collections.defaultdict(collections.Counter)
    for path in sorted(Path(root).rglob("cycles.jsonl")):
        rows = [json.loads(line) for line in path.read_text(encoding="utf-8").splitlines()]
        device = next((r for r in rows if r["kind"] == "device"), None)
        if not device or not any(r["kind"] == "gauge" and r["good"] for r in rows):
            print(f"BAD {path.parent.name}: gauge did not pass, left out")
            continue
        for r in rows:
            if r["kind"] != "wake" or r["still_locked"]:
                continue
            for abi in (device["abi"], "all"):
                c = tally[(device["api"], abi, device["keyboard"])]
                c["tried"] += 1
                c["blank"] += r["blank"]
                c["not_shown"] += r["not_shown"]
                c["wm_hidden_while_blank"] += r["blank"] and r["wm_hidden"]
                c[f"blank wait={r['wait']}"] += r["blank"]
                c[f"blank mode={r['mode']}"] += r["blank"]
                if r["blank"]:
                    c[f"recovered by {r.get('recovered_by', 'waiting')}"] += 1
    for key, c in sorted(tally.items()):
        print(key, dict(c))
    main34 = {k[2]: c for k, c in tally.items() if k[0] == "34" and k[1] == "all"}
    if set(main34) != {"new", "old", "system"} or min(c["tried"] for c in main34.values()) < NEEDED:
        print("BAD verdict: cannot tell, a keyboard is missing or has under 300 tries")
        return
    new = main34["new"]
    others = ("old", "system")
    p = {k: fisher_greater(new["blank"], new["tried"], main34[k]["blank"], main34[k]["tried"]) for k in others}
    print("one-sided p, new higher than:", p)
    if new["blank"] >= 3 and max(p.values()) < 0.05:
        print("BAD verdict: the new keyboard is clearly higher; ours to fix")
    elif new["blank"] >= 3 and min(p.values()) >= 0.05 and all(main34[k]["blank"] for k in others):
        print("ok verdict: all three alike; system behaviour")
    else:
        print("BAD verdict: cannot tell")


if __name__ == "__main__":
    main(sys.argv[1])
