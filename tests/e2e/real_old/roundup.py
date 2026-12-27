"""把各台的结果汇成一张表：哪些项验过、哪些红、哪些没人验。用法 roundup.py <放着各台产物的目录>"""
import json
import sys
from pathlib import Path

from batch import OWNED

NEVER = {"english-user-word": "the old 26 key english mode commits directly, there is no such data"}
CHECKS = {"wubi": ("wubi-scheme", "wubi-typed"), "english-frequency": ("english-frequency",),
          "pinned": ("pinned-clip",), "recent-emoji": ("recent-emoji",), "recent-symbol": ("recent-symbol",),
          "app-mode": ("app-mode-file", "app-mode-typed"), "statistics": ("statistics",),
          "helpcode": ("helpcode",), "skin": ("skin-listed",)}


def main():
    results = {}
    for path in Path(sys.argv[1]).glob("*/summary.json"):
        summary = json.loads(path.read_text(encoding="utf-8"))
        for key in summary.get("owned", []):
            results[key] = summary
    for key in (key for owned in OWNED.values() for key in owned):
        summary = results.get(key)
        if summary is None or key not in summary.get("made", {}):
            state = "NOT VERIFIED (not created in the old app)"
        else:
            steps = summary["steps"]
            passed = all(steps.get(f"new-{name}", {}).get("ok") for name in CHECKS[key])
            state = "verified" if passed else "FAILED"
            if key == "wubi" and "written-by-test" in summary:
                state += " (code table put in by the test, not downloaded by the old app)"
        print(f"ITEM {key}: {state}")
    for key, why in NEVER.items():
        print(f"ITEM {key}: NOT VERIFIED ({why})")


if __name__ == "__main__":
    main()
