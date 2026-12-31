import hashlib
import json
import statistics

import keys

KINDS = ("无错", "落到别的键", "extra", "omit", "swap", "neighbor", "ghost")


def load(path):
    with open(path, encoding="utf-8") as source:
        return json.load(source)


def strayed(case):
    for stroke in case["strokes"]:
        centers = keys.NINE_CENTERS if stroke["key"] in keys.NINE_CENTERS else keys.CENTERS
        cx, cy = centers[stroke["key"]]
        if keys.landed(cx + stroke["dx"], cy + stroke["dy"], centers) != stroke["key"]:
            return True
    return False


def kinds(case):
    found = set(case["errors"])
    if strayed(case):
        found.add("落到别的键")
    return found or {"无错"}


def digest(case):
    text = json.dumps([case["profile"], case["pinyin"], case["strokes"]], sort_keys=True)
    return hashlib.sha256(text.encode()).hexdigest()[:16]


def outcomes(cases, results):
    rows = []
    for case, result in zip(cases, results, strict=True):
        top = result["top"]
        rows.append(dict(id=digest(case), profile=case["profile"], pinyin=case["pinyin"], text=case["text"],
                         got=top[0] if top else "", first=bool(top) and top[0] == case["text"],
                         top3=case["text"] in top[:3] if result.get("ranked", True) else None,
                         ms=result.get("ms", [])))
    return rows


def counted(rows):
    ranked = [row["top3"] for row in rows if row["top3"] is not None]
    return dict(n=len(rows), first=sum(row["first"] for row in rows), top3=sum(ranked) if ranked else None)


def summarize(cases, rows):
    table = {}
    for name in dict.fromkeys(case["profile"] for case in cases):
        chosen = [(case, row) for case, row in zip(cases, rows) if case["profile"] == name]
        entry = counted([row for _, row in chosen])
        times = sorted(ms for _, row in chosen for ms in row["ms"])
        if times:
            entry.update(ms_mean=statistics.fmean(times), ms_p95=times[len(times) * 95 // 100])
        entry["by_error"] = {}
        for kind in KINDS:
            inside = [row for case, row in chosen if kind in kinds(case)]
            if inside:
                entry["by_error"][kind] = counted(inside)
        table[name] = entry
    return table


def compare(old, new):
    if [row["id"] for row in old] != [row["id"] for row in new]:
        raise SystemExit("两次结果用的不是同一批落点，不能对照")
    pairs = list(zip(old, new))
    better = [dict(b, was=a["got"]) for a, b in pairs if b["first"] and not a["first"]]
    worse = [dict(b, was=a["got"]) for a, b in pairs if a["first"] and not b["first"]]
    return better, worse


def show(table):
    def share(row, name):
        return "-" if row[name] is None else f"{row[name]} ({row[name] / row['n']:.0%})"

    lines = ["档\t句数\t首选正确\t前三正确\t单键耗时均值/p95(ms)"]
    for name, row in table.items():
        cost = f"{row['ms_mean']:.2f}/{row['ms_p95']:.2f}" if "ms_mean" in row else "-"
        lines.append(f"{name}\t{row['n']}\t{share(row, 'first')}\t{share(row, 'top3')}\t{cost}")
    lines.append("")
    lines.append("按错误类型（同一句可以落在多类）：档\t类型\t句数\t首选正确\t前三正确")
    for name, row in table.items():
        for kind, inside in row["by_error"].items():
            lines.append(f"{name}\t{kind}\t{inside['n']}\t{share(inside, 'first')}\t{share(inside, 'top3')}")
    return "\n".join(lines)


def finish(cases, rows, out=None, against=None):
    print(show(summarize(cases, rows)))
    if out:
        with open(out, "w", encoding="utf-8", newline="\n") as target:
            json.dump(rows, target, ensure_ascii=False)
    if against:
        better, worse = compare(load(against), rows)
        for title, moved in (("变好", better), ("变坏", worse)):
            print(f"\n{title} {len(moved)} 句")
            for row in moved:
                print(f"{row['profile']}\t{row['pinyin']}\t要 {row['text']}\t原 {row['was']}\t现 {row['got']}")
