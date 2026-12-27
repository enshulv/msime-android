"""把编辑框里的文字与用户想写的逐字比对。"""

import json

FATAL = ("missing", "extra", "wrong", "swapped", "late", "changed-later", "missent", "crash", "no-response", "shown-differs")


def differences(expected, actual):
    """带相邻换位的编辑距离对齐；位置是 `expected` 里的下标。"""
    n, m = len(expected), len(actual)
    cost = [[i + j if not i or not j else 0 for j in range(m + 1)] for i in range(n + 1)]
    swapped = lambda i, j: (i > 1 and j > 1 and expected[i - 1] == actual[j - 2]
                            and expected[i - 2] == actual[j - 1] and expected[i - 1] != expected[i - 2])
    for i in range(1, n + 1):
        for j in range(1, m + 1):
            cost[i][j] = min(cost[i - 1][j] + 1, cost[i][j - 1] + 1,
                             cost[i - 1][j - 1] + (expected[i - 1] != actual[j - 1]))
            if swapped(i, j):
                cost[i][j] = min(cost[i][j], cost[i - 2][j - 2] + 1)
    issues, i, j = [], n, m
    while i or j:
        if swapped(i, j) and cost[i][j] == cost[i - 2][j - 2] + 1:
            issues.append({"kind": "swapped", "at": i - 2, "expected": expected[i - 2:i], "got": actual[j - 2:j]})
            i, j = i - 2, j - 2
        elif i and j and cost[i][j] == cost[i - 1][j - 1] + (expected[i - 1] != actual[j - 1]):
            if expected[i - 1] != actual[j - 1]:
                issues.append({"kind": "wrong", "at": i - 1, "expected": expected[i - 1], "got": actual[j - 1]})
            i, j = i - 1, j - 1
        elif i and cost[i][j] == cost[i - 1][j] + 1:
            issues.append({"kind": "missing", "at": i - 1, "expected": expected[i - 1], "got": ""})
            i -= 1
        else:
            issues.append({"kind": "extra", "at": i, "expected": "", "got": actual[j - 1]})
            j -= 1
    return issues[::-1]


def watch(read, clock, sleep, expected, budget_ms, limit_ms, settle_ms, poll_ms=50):
    """等编辑框出现 `expected`，再确认它保持不变。

    返回 (最终文字, 问题列表)。超过 `budget_ms` 才到的文字即使最后正确也记为晚到。
    """
    start = clock()
    text = read()
    while text != expected and (clock() - start) * 1000 < limit_ms:
        sleep(poll_ms / 1000)
        text = read()
    waited = (clock() - start) * 1000
    if text != expected:
        return text, differences(expected, text)
    issues = [{"kind": "late", "at": len(expected), "expected": expected, "got": f"{waited:.0f} ms"}] \
        if waited > budget_ms else []
    sleep(settle_ms / 1000)
    later = read()
    if later != expected:
        issues.append({"kind": "changed-later", "at": 0, "expected": expected, "got": later})
    return later, issues


def percentile(values, fraction):
    if not values:
        return None
    ordered = sorted(values)
    return ordered[min(len(ordered) - 1, max(0, round(fraction * len(ordered) + 0.5) - 1))]


def parse_dump(text):
    """输入法自报正在显示什么，取自 `dumpsys activity service`。

    只有可调试包输出一行 `MSIME-DUMP {json}`：preedit、candidates（当前页）、highlight、page。没有则返回 None。
    """
    for line in text.splitlines():
        head, found, body = line.strip().partition("MSIME-DUMP ")
        if found and not head:
            return json.loads(body)
    return None


def summarize(records, latencies, memory, heights):
    chars = sum(r["chars"] for r in records)
    keys = sum(r["keys"] for r in records)
    words = sum(r["words"] for r in records)
    kinds = {}
    for record in records:
        for issue in record["issues"]:
            kinds[issue["kind"]] = kinds.get(issue["kind"], 0) + 1
    return {
        "messages": len(records),
        "messages_with_issues": sum(bool(r["issues"]) for r in records),
        "chars": chars,
        "keys_per_char": round(keys / chars, 3) if chars else None,
        "first_candidate_hit_rate": round(sum(r["first_hits"] for r in records) / words, 3) if words else None,
        "commits_checked_against_candidates": sum(r.get("shown", 0) for r in records),
        "latency_p50_ms": percentile(latencies, 0.5),
        "latency_p95_ms": percentile(latencies, 0.95),
        "memory_pss_kb": memory,
        "keyboard_heights": sorted(set(heights)),
        "issues": kinds,
        "passed": not any(kind in FATAL for kind in kinds) and len(set(heights)) <= 1,
    }
