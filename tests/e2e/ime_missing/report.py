"""把各台的逐次记录汇成计数表。用法 report.py <放着各台产物的目录>"""
import collections
import json
import math
import sys
from pathlib import Path


def fisher_more(a, n, b, m):
    """两组出现次数 a/n 与 b/m，零假设下第一组至少这么多的单侧概率。"""
    total, events = n + m, a + b
    if not events:
        return 1.0
    return sum(math.comb(events, k) * math.comb(total - events, n - k)
               for k in range(a, min(events, n) + 1)) / math.comb(total, n)


def table(records, keys):
    counts = collections.defaultdict(collections.Counter)
    for record in records:
        counts[tuple(record[key] for key in keys)][record["outcome"]] += 1
    print("\n## by " + ", ".join(keys))
    for cell, outcomes in sorted(counts.items(), key=str):
        measured = outcomes["ok"] + outcomes["late"] + outcomes["missing"]
        missing = outcomes["missing"]
        # 一次都没出现时给 95% 上界
        rate = f"{missing / measured * 1000:.2f} per 1000" if missing else f"< {3000 / max(measured, 1):.2f} per 1000"
        print(f"{dict(zip(keys, cell))}: missing {missing}/{measured} ({rate}); {dict(outcomes)}")
    return counts


def main():
    for folder in sorted({path.parent.name.rsplit("-", 1)[0] for path in Path(sys.argv[1]).glob("*/cycles.jsonl")}):
        records = []
        for path in Path(sys.argv[1]).glob(f"{folder}-*/cycles.jsonl"):
            records += [json.loads(line) for line in path.read_text(encoding="utf-8").splitlines() if line]
        print(f"\n# {folder}: {len(records)} cycles")
        by_ime = table(records, ("ime",))
        table(records, ("ime", "auto"))
        table(records, ("ime", "load"))
        table(records, ("ime", "from_closed"))
        table(records, ("ime", "warm"))
        counts = {cell[0]: (c["missing"], c["ok"] + c["late"] + c["missing"]) for cell, c in by_ime.items()}
        for first in counts:
            for second in counts:
                if first != second:
                    print(f"one-sided p that {first} misses more than {second}: "
                          f"{fisher_more(*counts[first], *counts[second]):.4f}")
        # 两个量具读数不一致的次数：窗口服务说在屏幕上、界面树里没有
        split = collections.Counter(r["ime"] for r in records
                                    if r["outcome"] == "missing" and r["last"]["window"].get("isOnScreen") == "true")
        print(f"missing although the window manager says on screen: {dict(split)}")


if __name__ == "__main__":
    main()
