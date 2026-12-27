"""汇总各台的 cycles.jsonl，按跑之前写好的判法下结论。用法：judge.py <产物目录>

B＝系统记为显示、屏上空白、窗口管理器也记为可见。熄屏（没有锁屏）与转横屏分开判，按下面的次序取第一条成立的：
  1. 新版任一次 B 的现场里，我们的缓冲图层被标隐藏、没有缓冲区，或输入法的 leash 图层没被标隐藏
     → 与「内容在、被系统的 leash 藏住」不同，可能是我们没画出来，逐个看现场；
  2. 系统键盘或旧版也出现过 B → 系统行为（不是我们键盘独有）。另报新版对系统键盘的单侧 Fisher p，
     小于 0.05 时注明「我们更容易触发」；
  3. 新版 B 至少 3 次、系统键盘 0 次、p 小于 0.05 → 只在我们键盘上触发，按缺陷往下查；
  4. 其余 → 分不出。
A（窗口管理器记为隐藏）只报数与 p，回答旧版的 0 是不是偶然，不下结论。
"""
import collections
import json
import sys
from math import comb
from pathlib import Path


def fisher_greater(a, n, b, m):
    """a/n 高于 b/m 的单侧 p。"""
    total, hits = n + m, a + b
    return sum(comb(n, x) * comb(m, hits - x) for x in range(a, min(n, hits) + 1) if hits - x <= m) / comb(total, hits)


def unlike_hidden_leash(layers):
    """现场与「缓冲在、缓冲层没藏、leash 藏着」不一样。"""
    buffer, leash = layers.get("buffer"), layers.get("leash")
    return (not buffer or not leash or buffer["hidden"] or not buffer["buffer"] or buffer["buffer"][0] == 0
            or not leash["hidden"])


def main(root):
    tally = collections.defaultdict(collections.Counter)
    odd = collections.defaultdict(list)
    for path in sorted(Path(root).rglob("cycles.jsonl")):
        rows = [json.loads(line) for line in path.read_text(encoding="utf-8").splitlines()]
        device = next((r for r in rows if r["kind"] == "device"), None)
        gauges = [r["good"] for r in rows if r["kind"] == "gauge"]
        if not device or not gauges or not all(gauges):
            print(f"BAD {path.parent.name}: gauge did not pass, left out")
            continue
        for r in rows:
            if r["kind"] != "try" or r["still_locked"]:
                continue
            c = tally[(device["action"], device["keyboard"])]
            c["tried"] += 1
            c["A"] += r["signature"] == "A"
            c["B"] += r["signature"] == "B"
            c["not_shown"] += r["not_shown"]
            if r["signature"] == "B":
                c[f"B recovered by {r.get('recovered_by', 'waiting')}"] += 1
                for name in r.get("did_not_help", ()):
                    c[f"B not helped by {name}"] += 1
                if device["keyboard"] == "new" and "layers" in r and unlike_hidden_leash(r["layers"]):
                    odd[device["action"]].append((path.parent.name, r["number"], r["layers"]))
    for key, c in sorted(tally.items()):
        print(key, dict(c))
    for action in sorted({k[0] for k in tally}):
        by = {k[1]: c for k, c in tally.items() if k[0] == action}
        new, system = by.get("new"), by.get("system")
        if not new or not system:
            print(f"BAD verdict {action}: cannot tell, a keyboard is missing")
            continue
        for kind in "AB":
            for other, c in by.items():
                if other != "new":
                    print(f"{action} {kind}: new {new[kind]}/{new['tried']} vs {other} {c[kind]}/{c['tried']}, "
                          f"one-sided p {fisher_greater(new[kind], new['tried'], c[kind], c['tried']):.3f}")
        p = fisher_greater(new["B"], new["tried"], system["B"], system["tried"])
        if odd[action]:
            print(f"BAD verdict {action}: a case unlike a hidden leash, read it: {odd[action]}")
        elif any(c["B"] for name, c in by.items() if name != "new"):
            print(f"ok verdict {action}: other keyboards show B too, system behaviour"
                  + ("; ours triggers it more" if p < 0.05 else ""))
        elif new["B"] >= 3 and p < 0.05:
            print(f"BAD verdict {action}: only our keyboard triggers it")
        else:
            print(f"BAD verdict {action}: cannot tell")


if __name__ == "__main__":
    main(sys.argv[1])
