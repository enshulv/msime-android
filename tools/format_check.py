#!/usr/bin/env python3
import argparse
import os
import shutil
import subprocess
import sys

sys.dont_write_bytecode = True
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

from checks.repo import Comparison, GitError, Repo  # noqa: E402

CLANG_MAJOR = "18"
KTLINT_VERSION = "1.8.0"
CPP = (".c", ".cc", ".cpp", ".h", ".hpp")
CPP_ROOTS = ("engine/", "tests/", "app/src/")
KOTLIN = (".kt", ".kts")
SKIPPED = 3


def find_clang_format():
    for name in (os.environ.get("CLANG_FORMAT"), "clang-format-" + CLANG_MAJOR, "clang-format"):
        path = name and shutil.which(name)
        if path:
            version = subprocess.run([path, "--version"], capture_output=True, text=True).stdout
            if "version %s." % CLANG_MAJOR in version:
                return [path]
    return None


def find_ktlint():
    cached = os.path.join(os.path.expanduser("~"), ".cache", "msime-tools", "ktlint-" + KTLINT_VERSION)
    jar = os.environ.get("KTLINT") or shutil.which("ktlint") or (cached if os.path.isfile(cached) else None)
    if not jar or not shutil.which("java"):
        return None
    with open(jar, "rb") as handle:
        head = handle.read(512)
    return ["java", "-jar", jar] if b"PK\x03\x04" in head else [jar]


TOOLS = (
    ("clang-format " + CLANG_MAJOR, find_clang_format,
     lambda f: f.endswith(CPP) and f.startswith(CPP_ROOTS), ["--dry-run", "--Werror"],
     "sudo apt install clang-format-%s（macOS：brew install llvm@%s）" % (CLANG_MAJOR, CLANG_MAJOR),
     "clang-format-%s -i <文件>" % CLANG_MAJOR),
    ("ktlint " + KTLINT_VERSION + "（还需要 JDK）", find_ktlint, lambda f: f.endswith(KOTLIN), ["--relative"],
     "bash tools/install-ktlint.sh，JDK 用 sudo apt install openjdk-17-jdk", "ktlint -F <文件>"),
)


def changed_files(repo, comparison):
    return sorted({path for status, _, path in comparison.changes() if status != "D" and repo.exists(path)})


def main():
    for stream in (sys.stdout, sys.stderr):
        stream.reconfigure(encoding="utf-8", errors="replace")
    parser = argparse.ArgumentParser(description="改动过的文件的格式检查")
    parser.add_argument("--base", required=True)
    parser.add_argument("--allow-missing-tools", action="store_true")
    options = parser.parse_args()
    repo = Repo(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
    try:
        comparison = Comparison(repo, options.base)
        changed = changed_files(repo, comparison)
    except (GitError, OSError) as error:
        print("无法和基线 %s 比较，跳过格式检查：%s" % (options.base, error))
        return SKIPPED
    failed = skipped = False
    for name, find, wanted, arguments, install, fix in TOOLS:
        files = [f for f in changed if wanted(f)]
        if not files:
            continue
        command = find()
        if command is None:
            print("缺少 %s，%d 个改动文件没查格式。安装：%s" % (name, len(files), install))
            skipped = True
            failed = failed or not options.allow_missing_tools
            continue
        result = subprocess.run(command + arguments + files, cwd=repo.root, capture_output=True)
        if result.returncode != 0:
            print((result.stdout + result.stderr).decode("utf-8", "replace")[-6000:])
            print("格式不对。正确写法：%s" % fix)
            failed = True
    if failed:
        return 1
    return SKIPPED if skipped else 0


if __name__ == "__main__":
    sys.exit(main())
