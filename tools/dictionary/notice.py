import argparse
import os
import sys
import tomllib

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
BEGIN = "<!-- dictionary-credits:begin -->"
END = "<!-- dictionary-credits:end -->"
DATA = "licenses/dictionary-data.txt"
LICENSE_TEXTS = {
    "Apache-2.0": ("licenses/Apache-2.0.txt",),
    "BSD": (DATA,),
    "BSD-2-Clause": (DATA,),
    "CC-BY-4.0": ("licenses/CC-BY-4.0.txt", DATA),
    "GPL-3.0": ("licenses/GPL-3.0.txt",),
    "GPL-3.0-only": ("licenses/GPL-3.0.txt",),
    "GPL-3.0-or-later": ("licenses/GPL-3.0.txt",),
    "LGPL-2.1-or-later": ("licenses/LGPL-2.1.txt",),
    "LGPL-3.0-only": ("licenses/LGPL-3.0.txt", "licenses/GPL-3.0.txt"),
    "MIT": (DATA,),
    "SCOWL": (DATA,),
    "Unicode-3.0": (DATA,),
    "Unlicense": (DATA,),
}


def section(registry):
    used = {}
    for asset in tomllib.loads(registry)["asset"]:
        for credit in asset.get("credits", []):
            used.setdefault(credit, []).append(asset["path"].rsplit("/", 1)[-1])
    return "".join("- %s\n  用于：%s\n" % (credit, "、".join(sorted(used[credit]))) for credit in sorted(used))


def replace(text, body):
    head, begin, rest = text.partition(BEGIN + "\n")
    _, end, tail = rest.partition(END)
    if not begin or not end:
        raise ValueError("NOTICE.md 缺少 %s 与 %s" % (BEGIN, END))
    return head + begin + body + end + tail


def main(argv=None):
    parser = argparse.ArgumentParser()
    parser.add_argument("--check", action="store_true")
    check = parser.parse_args(argv).check
    path = os.path.join(ROOT, "NOTICE.md")
    with open(path, encoding="utf-8") as handle:
        text = handle.read()
    with open(os.path.join(ROOT, "contracts", "assets.toml"), encoding="utf-8") as handle:
        updated = replace(text, section(handle.read()))
    if check:
        return 0 if updated == text else 1
    with open(path, "w", encoding="utf-8", newline="\n") as handle:
        handle.write(updated)
    return 0


if __name__ == "__main__":
    sys.exit(main())
