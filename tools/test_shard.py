#!/usr/bin/env python3
import os
import re
import sys
import zlib

SOURCE_ROOTS = ("app/src/test/java", "app/src/test/kotlin")
_PACKAGE = re.compile(r"^package[ \t]+([\w.]+)", re.M)
_DECLARATION = re.compile(
    r"^(?:@[\w.]+(?:\(.*?\))?[ \t]+)*(?:(?:public|internal|private|abstract|open|final|data|sealed|enum|value|annotation|inline)[ \t]+)*"
    r"(?:class|object|interface)[ \t]+(\w+)", re.M)
_ANY_TOP_LEVEL_CLASS = re.compile(r"^(?![ \t/*]).*?(?<![:\w.])class[ \t]+(\w+)", re.M)
_TEST = re.compile(r"@Test\b")


def sources(root):
    for part in SOURCE_ROOTS:
        for folder, _, names in os.walk(os.path.join(root, part)):
            for name in names:
                if not name.endswith((".kt", ".java")):
                    continue
                with open(os.path.join(folder, name), encoding="utf-8", errors="replace") as handle:
                    text = handle.read()
                package = _PACKAGE.search(text)
                yield package.group(1) + "." if package else "", text


def classes(root):
    return sorted({prefix + declared for prefix, text in sources(root) for declared in _DECLARATION.findall(text)})


def unlisted(root):
    listed = set(classes(root))
    declared = {prefix + name for prefix, text in sources(root) if _TEST.search(text)
                for name in _ANY_TOP_LEVEL_CLASS.findall(text)}
    return sorted(declared - listed)


def group(root, shard, total):
    return [name for name in classes(root) if zlib.crc32(name.encode("utf-8")) % total == shard]


def excluded(root, shard, total):
    kept = set(group(root, shard, total))
    return [name.replace(".", "/") + suffix for name in classes(root) if name not in kept
            for suffix in (".class", "$*.class")]


def run(root, arguments):
    if len(arguments) != 2 or not all(value.isdigit() for value in arguments) or int(arguments[0]) >= int(arguments[1]):
        print("usage: tools/test_shard.py SHARD TOTAL", file=sys.stderr)
        return 2
    missed = unlisted(root)
    if missed:
        print("test classes no group lists, write each declaration on its own line: " + ", ".join(missed),
              file=sys.stderr)
        return 1
    print("\n".join(excluded(root, int(arguments[0]), int(arguments[1]))))
    return 0


if __name__ == "__main__":
    sys.exit(run(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), sys.argv[1:]))
