#!/usr/bin/env python3
import os
import subprocess
import sys
import tempfile
from concurrent.futures import ThreadPoolExecutor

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


def options(root, jdk_home, compiler="g++"):
    jdk = os.path.join(jdk_home, "include")
    platform = sorted(entry.path for entry in os.scandir(jdk) if entry.is_dir())
    includes = [jdk] + platform + [os.path.join(root, part) for part in INCLUDE_ROOTS]
    flags = [compiler, "-std=c++17", "-O2", "-shared", "-fPIC", *VENDORED_DEFINES]
    return flags + ["-I" + path for path in includes]


def job_count(environment):
    asked = environment.get("MSIME_BUILD_JOBS", "")
    if asked:
        return max(int(asked), 1)
    return len(os.sched_getaffinity(0)) if hasattr(os, "sched_getaffinity") else os.cpu_count() or 1


def build(root, library, jdk_home):
    found, shared = sources(root), options(root, jdk_home)
    with tempfile.TemporaryDirectory(prefix="msime-host-engine-") as folder:
        objects = [os.path.join(folder, "%d.o" % index) for index in range(len(found))]
        lines = [shared + ["-c", source, "-o", target] for source, target in zip(found, objects)]
        with ThreadPoolExecutor(job_count(os.environ)) as pool:
            results = list(pool.map(lambda line: subprocess.run(line, capture_output=True), lines))
        for result in results:
            sys.stderr.write(result.stderr.decode("utf-8", "replace"))
        failed = [source for source, result in zip(found, results) if result.returncode]
        if failed:
            print("编译失败的源文件：%s" % "、".join(failed), file=sys.stderr)
            return 1
        return subprocess.run(shared + objects + ["-o", library]).returncode


if __name__ == "__main__":
    tree = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    sys.exit(build(tree, sys.argv[1], sys.argv[2]))
