#!/usr/bin/env python3
import os
import subprocess
import sys

SOURCE_ROOTS = ("engine/src", "app/src/main/cpp")
INCLUDE_ROOTS = ("engine/include", "engine/src", "app/src/main/cpp", "engine/third_party/kenlm")
VENDORED_ROOT = "engine/third_party"
VENDORED_DEFINES = ("-DKENLM_MAX_ORDER=6", "-DNDEBUG")


def sources(root):
    found = []
    for part in SOURCE_ROOTS:
        for directory, _, names in os.walk(os.path.join(root, part)):
            found += [os.path.join(directory, name) for name in names if name.endswith(".cpp")]
    for directory, _, names in os.walk(os.path.join(root, VENDORED_ROOT)):
        found += [os.path.join(directory, name) for name in names
                  if name.endswith(".cc") and not name.endswith("_main.cc")]
    return sorted(found)


def command(root, library, jdk_home, compiler="g++"):
    jdk = os.path.join(jdk_home, "include")
    platform = sorted(entry.path for entry in os.scandir(jdk) if entry.is_dir())
    includes = [jdk] + platform + [os.path.join(root, part) for part in INCLUDE_ROOTS]
    flags = [compiler, "-std=c++17", "-O2", "-shared", "-fPIC", *VENDORED_DEFINES]
    return flags + ["-I" + path for path in includes] + sources(root) + ["-o", library]


if __name__ == "__main__":
    tree = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    sys.exit(subprocess.run(command(tree, sys.argv[1], sys.argv[2])).returncode)
