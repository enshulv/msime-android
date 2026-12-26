#!/usr/bin/env python3
import atexit
import os
import shutil
import subprocess
import sys
import tarfile
import tempfile
import time
from concurrent.futures import ThreadPoolExecutor, as_completed

sys.dont_write_bytecode = True
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import android_sdk  # noqa: E402
from checks.repo import GitError, forget_hook_environment, git  # noqa: E402

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SKIPPED = 3
BASES = ("origin/develop", "develop", "origin/main", "main")


def find_base():
    candidates = [os.environ["GATE_BASE"]] if os.environ.get("GATE_BASE") else BASES
    for name in candidates:
        try:
            git(ROOT, "rev-parse", "--verify", "--quiet", name + "^{commit}")
            return name
        except (GitError, OSError):
            pass
    return None


def script(name, *arguments):
    return [sys.executable, "-B", os.path.join(ROOT, "tools", name)] + list(arguments)


def base_checks(base):
    try:
        git(ROOT, "cat-file", "-e", base + ":tools/check.py")
    except GitError:
        return "跳过：基线还没有闸门脚本"
    directory = tempfile.mkdtemp(prefix="msime-base-gates-")
    atexit.register(shutil.rmtree, directory, True)
    archive = os.path.join(directory, "tools.tar")
    git(ROOT, "archive", "-o", archive, base, "tools")
    with tarfile.open(archive) as packed:
        packed.extractall(directory)
    return [sys.executable, "-B", os.path.join(directory, "tools", "check.py"), "--root", ROOT, "--base", base]


def android_command():
    missing = []
    if not shutil.which("java") and not os.environ.get("JAVA_HOME"):
        missing.append("JDK 17（sudo apt install openjdk-17-jdk）")
    if not android_sdk.from_environment(os.environ) and not os.path.exists(os.path.join(ROOT, "local.properties")):
        missing.append("Android SDK 与 NDK（装 Android Studio 或 cmdline-tools，设 ANDROID_HOME 或写 local.properties）")
    if missing:
        return "缺少 " + "、".join(missing) + "（三种系统的装法：tools/gate.sh --doctor）"
    wrapper = [os.path.join(ROOT, "gradlew.bat")] if os.name == "nt" else ["bash", "gradlew"]
    return [wrapper + ["testDebugUnitTest", "assembleDebug", "assembleDebugAndroidTest",
                       "lintDebug", "--continue", "--console=plain"],
            wrapper + ["testDebugUnitTest", "-PandroidNine", "--console=plain"]]


def steps(quick):
    base = find_base()
    bash = shutil.which("bash")
    found = [("检查脚本自测", script(os.path.join("tests", "run.py"), *(["--quick"] if quick else [])))]
    found.append(("结构与内容检查", script("check.py", *(["--base", base] if base and not quick else []))))
    if base:
        found.append(("基线版本的检查", base_checks(base)))
        found.append(("格式", script("format_check.py", "--base", base,
                                      *(["--allow-missing-tools"] if quick else []))))
    else:
        found.append(("格式与基线比较", "跳过：找不到基线（不是 git 仓库，或没有 %s），可设 GATE_BASE" % "、".join(BASES)))
    if quick:
        return found
    found.append(("引擎测试", [bash, "tests/run_tests.sh"] if bash else "缺少 bash：在 Linux、macOS 或 WSL 里跑"))
    found.append(("ASan 与 UBSan", script("sanitize.py")))
    if base:
        found.append(("引擎改动行覆盖", script("changed_coverage.py", "--base", base)))
        found.append(("新测试咬得住", script("prove_red.py", base)))
    found.append(("单元测试、APK 与 lint", android_command()))
    return found


def run(name, command):
    started = time.monotonic()
    if isinstance(command, str):
        return name, SKIPPED if command.startswith("跳过") else 1, command, 0.0
    code, output = 0, ""
    for part in command if isinstance(command[0], list) else [command]:
        result = subprocess.run(part, cwd=ROOT, capture_output=True,
                                env=dict(os.environ, PYTHONDONTWRITEBYTECODE="1"))
        code = code or result.returncode
        output += (result.stdout + result.stderr).decode("utf-8", "replace")
    return name, code, output.strip(), time.monotonic() - started


def main():
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    arguments = sys.argv[1:]
    if arguments == ["--doctor"]:
        import doctor
        return doctor.main()
    if arguments not in ([], ["--quick"]):
        print("用法：tools/gate.sh [--quick | --doctor]")
        return 2
    forget_hook_environment()
    failed, skipped = [], []
    planned = steps(bool(arguments))
    with ThreadPoolExecutor(len(planned)) as pool:
        for future in as_completed([pool.submit(run, *step) for step in planned]):
            name, code, output, seconds = future.result()
            state = "通过" if code == 0 else "跳过" if code == SKIPPED else "没过"
            print("== %s：%s（%.1f 秒）" % (name, state, seconds), flush=True)
            if code != 0:
                print(output[-8000:], flush=True)
                (skipped if code == SKIPPED else failed).append(name)
            else:
                for line in output.split("\n"):
                    if line.startswith(("提示：", "跳过")):
                        print(line)
    if skipped:
        print("跳过的项：" + "、".join(skipped))
    print("没过的项：" + "、".join(failed) if failed else "闸门通过")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
