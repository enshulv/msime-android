#!/usr/bin/env python3
import json
import os
import subprocess
import sys

DOCUMENT_FILES = ("README.md", "AGENTS.md", "app/AGENTS.md", "engine/AGENTS.md")
APPLICATION_ROOTS = ("app/src/main/java/", "app/src/main/kotlin/", "app/src/main/res/", "app/src/debug/",
                     "app/src/test/java/", "app/src/test/kotlin/")
ENGINE_SIDE_INSIDE_APPLICATION = (
    "app/src/main/res/font/",
    "app/src/main/res/raw/",
    "app/src/test/kotlin/app/msime/android/testing/",
    "app/src/main/java/app/msime/android/settings/SettingKeys.kt",
    "app/src/main/java/app/msime/android/settings/SettingCatalog.kt",
)
APPLICATION_FILES = ("app/src/main/AndroidManifest.xml",)
CONDITIONAL_JOBS = {"engine": "engine", "sanitize": "engine", "android": "android", "unit": "android"}
UNCONDITIONAL_JOBS = ("scope", "checks")
EVERYTHING = {"engine": "run", "android": "run"}
FULLY_CHECKED_BRANCHES = ("main", "develop")
RULES_PATH = "tools/ci_scope.py"


def is_document(path):
    return path in DOCUMENT_FILES or (path.startswith("docs/") and path.endswith(".md"))


def is_application(path):
    if path.startswith(ENGINE_SIDE_INSIDE_APPLICATION):
        return False
    return path in APPLICATION_FILES or path.startswith(APPLICATION_ROOTS)


def plan(paths):
    if not paths or any(".." in path.split("/") for path in paths):
        return dict(EVERYTHING)
    code = [path for path in paths if not is_document(path)]
    if not code:
        return {"engine": "skip", "android": "skip"}
    if all(map(is_application, code)):
        return {"engine": "skip", "android": "run"}
    return dict(EVERYTHING)


def git(root, *arguments):
    return subprocess.run(["git", "-C", root, *arguments], capture_output=True)


def decide(root, event, base, target):
    if event != "pull_request" or target not in FULLY_CHECKED_BRANCHES or not base:
        return dict(EVERYTHING)
    if git(root, "cat-file", "-e", "%s:%s" % (base, RULES_PATH)).returncode:
        return dict(EVERYTHING)
    diff = git(root, "diff", "--no-renames", "--name-only", "-z", base, "HEAD")
    if diff.returncode:
        return dict(EVERYTHING)
    return plan([path for path in diff.stdout.decode("utf-8", "replace").split("\0") if path])


def problems(needs, expected):
    chosen = needs.get("scope", {}).get("outputs", {})
    found = []
    if chosen != expected:
        found.append("scope: handed over %s, the gate works out %s" % (chosen, expected))
    for name in sorted({*UNCONDITIONAL_JOBS, *CONDITIONAL_JOBS, *needs}):
        result = needs.get(name, {}).get("result", "missing")
        left_out = name in CONDITIONAL_JOBS and chosen.get(CONDITIONAL_JOBS[name]) == "skip"
        if result != "success" and not (left_out and result == "skipped"):
            found.append("%s: %s" % (name, result))
    return found


def decide_from_environment():
    return decide(os.getcwd(), *(os.environ.get(name, "") for name in ("EVENT", "BASE", "TARGET")))


def main(arguments):
    if arguments == ["plan"]:
        chosen = decide_from_environment()
        for key, value in chosen.items():
            print("%s=%s" % (key, value))
        return 0
    if arguments == ["gate"]:
        needs = json.loads(os.environ["NEEDS"])
        for name, job in needs.items():
            print("%s: %s" % (name, job.get("result")))
        found = problems(needs, decide_from_environment())
        for line in found:
            print("red " + line)
        return 1 if found else 0
    print("usage: tools/ci_scope.py plan|gate")
    return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
