"""把各台的结果汇成一张表：哪些项验过、哪些红、哪些没人验。用法 roundup.py <放着各台产物的目录> [这次跑了哪几组]"""
import json
import sys
from pathlib import Path

from batch import OWNED

NEVER = {"japanese-user-word": "the released version has no storage for it (read from its source, not run)"}
CHECKS = {"wubi": ("wubi-scheme", "wubi-typed"), "english-frequency": ("english-frequency-listed",),
          "english-user-word": ("english-user-word",),
          "custom-shuangpin": ("shuangpin-layout", "shuangpin-typed"), "nine-key-custom": ("nine-key-listed",),
          "phrase-note-category": ("common-phrase-journal", "notes-listed", "categories-listed"),
          "clipboard-category": ("categorized-clip", "clipboard-categories-listed"),
          "community-skin": ("skin-file-kept", "skin-chosen", "kept-notice"), "symbol-pack": ("symbol-pack-kept", "plugins-listed"),
          "phrase-pack": ("phrase-pack-kept", "phrase-pack-journal"),
          "pinned": ("pinned-clip",), "recent-emoji": ("recent-emoji",), "recent-symbol": ("recent-symbol",),
          "app-mode": ("app-mode-file", "app-mode-typed"), "statistics": ("statistics",),
          "helpcode": ("helpcode",), "skin": ("skin-brought",)}


def main():
    results = {}
    for path in Path(sys.argv[1]).glob("*/summary.json"):
        summary = json.loads(path.read_text(encoding="utf-8"))
        for key in summary.get("owned", []):
            results[key] = summary
    groups = sys.argv[2:] or list(OWNED)
    for group in OWNED:
        if group not in groups:
            for key in OWNED[group]:
                print(f"ITEM {key}: not run this time ({group})")
    for key in (key for group in groups for key in OWNED[group]):
        summary = results.get(key)
        if summary is None or key not in summary.get("made", {}):
            state = "NOT VERIFIED (not created in the old app)"
        else:
            steps = summary["steps"]
            passed = all(steps.get(f"new-{name}", {}).get("ok") for name in CHECKS[key])
            state = "verified" if passed else "FAILED"
            if key in summary.get("written", {}):
                state += f" [{summary['written'][key]}]"
            else:
                state += " [made in the old app's own interface]"
            if key == "wubi" and "written-by-test" in summary:
                state += " (code table put in by the test, not downloaded by the old app)"
            if key == "english-frequency":
                state += " (the new app does not take the learned order; checked that it says so)"
        print(f"ITEM {key}: {state}")
    for key, why in NEVER.items():
        print(f"ITEM {key}: NOT VERIFIED ({why})")


if __name__ == "__main__":
    main()
