#!/usr/bin/env python3
import os
import re
import shutil
import subprocess
import sys

sys.dont_write_bytecode = True
TOOLS = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, TOOLS)

import format_check  # noqa: E402

OK, MISSING, WRONG, UNSUPPORTED = "通过", "缺失", "版本不对", "不适用"
PYTHON_FLOOR = (3, 11)
JDK_RANGE = (17, 21)
WSL_HINT = "原生 Windows 跑不了这一项，在 WSL2 里做：wsl --install -d Ubuntu-24.04，再在里面照 Linux 的装法"

LINUX, MAC, WINDOWS = "linux", "darwin", "win32"


def per_system(linux, mac, windows):
    return {LINUX: linux, MAC: mac, WINDOWS: windows}


class Item:
    def __init__(self, name, state, used_for, found="", install="", required=True):
        self.name, self.state, self.used_for = name, state, used_for
        self.found, self.install, self.required = found, install, required


class Machine:
    def __init__(self):
        self.system = MAC if sys.platform == "darwin" else WINDOWS if os.name == "nt" else LINUX
        self.python = sys.version_info[:3]
        self.env = os.environ

    def which(self, name):
        return shutil.which(name)

    def output(self, args):
        try:
            result = subprocess.run(args, capture_output=True, timeout=30)
        except (OSError, subprocess.TimeoutExpired):
            return None
        text = (result.stdout + result.stderr).decode("utf-8", "replace").strip()
        return text if result.returncode == 0 else None

    def isdir(self, path):
        return os.path.isdir(path)

    def read(self, path):
        try:
            with open(path, encoding="utf-8", errors="replace") as handle:
                return handle.read()
        except OSError:
            return None


def repository_text(root, relative):
    with open(os.path.join(root, *relative.split("/")), encoding="utf-8") as handle:
        return handle.read()


def wanted_versions(root):
    build = repository_text(root, "app/build.gradle.kts")
    tests = repository_text(root, "tests/CMakeLists.txt")
    return {
        "platform": re.search(r"compileSdk\s*=\s*(\d+)", build).group(1),
        "sdk_cmake": re.search(r'version\s*=\s*"(\d+\.\d+\.\d+)"', build).group(1),
        "cmake": re.search(r"cmake_minimum_required\(VERSION\s+([\d.]+)\)", tests).group(1),
    }


def numbers(text):
    return tuple(int(part) for part in text.split("."))


def version_in(banner, pattern=r"(\d+(?:\.\d+)*)"):
    match = re.search(pattern, banner or "")
    return match.group(1) if match else ""


class Examination:
    def __init__(self, machine, root):
        self.machine, self.root = machine, root
        self.wanted = wanted_versions(root)
        self.items = []

    def add(self, name, state, used_for, found="", install=None, required=True):
        hint = install.get(self.machine.system, "") if isinstance(install, dict) else install or ""
        self.items.append(Item(name, state, used_for, found, "" if state == OK else hint, required))

    def banner(self, program, flag="--version"):
        path = self.machine.which(program)
        return self.machine.output([path, flag]) if path else None

    def program(self, name, program, used_for, install, floor=None, flag="--version", required=True):
        banner = self.banner(program, flag)
        if banner is None:
            self.add(name, MISSING, used_for, install=install, required=required)
            return
        found = version_in(banner)
        old = floor and found and numbers(found) < numbers(floor)
        self.add(name, WRONG if old else OK, used_for, found + ("（要 %s 以上）" % floor if old else ""), install,
                 required)

    def basics(self):
        self.program("git", "git", "一切", per_system(
            "sudo apt install git", "brew install git（或 xcode-select --install）", "winget install Git.Git"))
        python = ".".join(map(str, self.machine.python))
        self.add("Python", OK if self.machine.python >= PYTHON_FLOOR else WRONG, "闸门与生成脚本",
                 python + ("" if self.machine.python >= PYTHON_FLOOR else "（要 3.11 以上）"), per_system(
                     "sudo apt install python3", "brew install python@3.12", "winget install Python.Python.3.12"))
        self.program("bash", "bash", "闸门、git hook、引擎测试", per_system(
            "sudo apt install bash", "系统自带", "winget install Git.Git（自带 Git Bash）"))

    def engine(self):
        tools = (
            ("CMake", "cmake", self.wanted["cmake"], "sudo apt install cmake", "brew install cmake"),
            ("make", "make", None, "sudo apt install make", "xcode-select --install"),
            ("C++ 编译器", "g++", None, "sudo apt install g++", "xcode-select --install"),
        )
        used_for = "引擎测试、golden"
        for name, program, floor, linux, mac in tools:
            if self.machine.system == WINDOWS:
                self.add(name, UNSUPPORTED, used_for, install=WSL_HINT, required=False)
            else:
                self.program(name, program, used_for, per_system(linux, mac, ""), floor)
        self.gcov()

    def gcov(self):
        used_for = "完整闸门的引擎改动行覆盖"
        if self.machine.system == WINDOWS:
            self.add("gcov", UNSUPPORTED, used_for, install=WSL_HINT, required=False)
            return
        install = per_system("sudo apt install g++（自带 gcov）",
                             "系统自带的 gcov 是 LLVM 版本，brew install gcc 后让 PATH 里的 gcov 指向 gcov-<版本>", "")
        banner = self.banner("gcov")
        required = self.machine.system == LINUX
        if banner is None:
            self.add("gcov", MISSING, used_for, install=install, required=required)
        elif "LLVM" in banner:
            self.add("gcov", WRONG, used_for, "LLVM 版本（要 GCC 的）", install, required)
        else:
            self.add("gcov", OK, used_for, required=required)

    def jdk(self):
        low, high = JDK_RANGE
        used_for = "单元测试、APK、ktlint"
        install = per_system("sudo apt install openjdk-17-jdk", "brew install --cask temurin@17",
                             "winget install EclipseAdoptium.Temurin.17.JDK")
        home = self.machine.env.get("JAVA_HOME")
        java = os.path.join(home, "bin", "java") if home else "java"
        banner = self.banner(java, "-version")
        compiler = os.path.join(home, "bin", "javac") if home else "javac"
        if banner is None or self.banner(compiler, "-version") is None:
            self.add("JDK", MISSING, used_for, install=install)
            return
        found = version_in(banner, r'version "([\d.]+)')
        major = numbers(found)[1 if found.startswith("1.") else 0] if found else 0
        good = low <= major <= high
        self.add("JDK", OK if good else WRONG, used_for, found + ("" if good else "（要 %d 到 %d）" % JDK_RANGE),
                 install)

    def formatters(self):
        major = format_check.CLANG_MAJOR
        install = per_system(
            "sudo apt install clang-format-%s，或 pipx install clang-format==%s.1.8" % (major, major),
            "pipx install clang-format==%s.1.8" % major, "pipx install clang-format==%s.1.8" % major)
        candidates = (self.machine.env.get("CLANG_FORMAT"), "clang-format-" + major, "clang-format")
        banners = [self.banner(name) for name in candidates if name]
        versions = [version_in(b, r"version (\d+(?:\.\d+)*)") for b in banners if b]
        matching = [v for v in versions if v.split(".")[0] == major]
        if matching:
            self.add("clang-format", OK, "格式检查", matching[0])
        elif versions:
            self.add("clang-format", WRONG, "格式检查", "%s（要 %s）" % (versions[0], major), install)
        else:
            self.add("clang-format", MISSING, "格式检查", install=install)
        self.ktlint()

    def ktlint(self):
        version = format_check.KTLINT_VERSION
        cached = os.path.join(os.path.expanduser("~"), ".cache", "msime-tools", "ktlint-" + version)
        present = (self.machine.env.get("KTLINT") or self.machine.which("ktlint")
                   or self.machine.read(cached) is not None)
        self.add("ktlint", OK if present else MISSING, "格式检查", version if present else "",
                 "bash tools/install-ktlint.sh")

    def sdk_directory(self):
        for name in ("ANDROID_HOME", "ANDROID_SDK_ROOT"):
            if self.machine.env.get(name):
                return self.machine.env[name]
        properties = self.machine.read(os.path.join(self.root, "local.properties")) or ""
        match = re.search(r"^sdk\.dir\s*=\s*(.+?)\s*$", properties, re.M)
        return match.group(1).replace("\\:", ":").replace("\\\\", "\\") if match else None

    def android(self):
        used_for = "单元测试、APK"
        sdk = self.sdk_directory()
        if not sdk or not self.machine.isdir(sdk):
            self.add("Android SDK", MISSING, used_for, install=per_system(
                *["装 Android Studio 或 command-line tools（developer.android.com/studio），"
                  "再设环境变量 ANDROID_HOME，或在仓库根写 local.properties：sdk.dir=<SDK 目录>"] * 3))
            return
        self.add("Android SDK", OK, used_for, sdk)
        packages = (
            ("SDK 平台", "platforms/android-" + self.wanted["platform"], "platforms;android-" + self.wanted["platform"]),
            ("SDK CMake", "cmake/" + self.wanted["sdk_cmake"], "cmake;" + self.wanted["sdk_cmake"]),
        )
        for name, directory, package in packages:
            present = self.machine.isdir(os.path.join(sdk, *directory.split("/")))
            self.add(name, OK if present else MISSING, used_for, install='sdkmanager "%s"' % package)
        accepted = self.machine.isdir(os.path.join(sdk, "licenses"))
        self.add("SDK 许可", OK if accepted else MISSING, used_for, install="sdkmanager --licenses")
        ndk = self.machine.isdir(os.path.join(sdk, "ndk"))
        self.add("NDK", OK if ndk else MISSING, used_for,
                 install="不用手装：接受许可后，第一次构建时 Gradle 自动下载", required=False)

    def device(self):
        used_for = "模拟器与真机验证"
        sdk = self.sdk_directory() or ""
        for name, directory, package in (("adb", "platform-tools", "platform-tools"),
                                         ("emulator", "emulator", "emulator")):
            path = self.machine.which(name) or (sdk and self.machine.which(os.path.join(sdk, directory, name)))
            self.add(name, OK if path else MISSING, used_for, install='sdkmanager "%s"' % package, required=False)
        image = "system-images/android-" + self.wanted["platform"]
        present = bool(sdk) and any(
            self.machine.isdir(os.path.join(sdk, *image.split("/"), tag, "x86_64")) for tag in ("google_apis", "default"))
        self.add("系统镜像", OK if present else MISSING, used_for,
                 install='sdkmanager "system-images;android-%s;google_apis;x86_64"（Apple 芯片把 x86_64 换成 arm64-v8a）'
                 % self.wanted["platform"], required=False)


def examine(machine, root):
    examination = Examination(machine, root)
    for step in (examination.basics, examination.engine, examination.jdk, examination.formatters,
                 examination.android, examination.device):
        step()
    return examination.items


def exit_code(items):
    return 1 if any(item.required and item.state != OK for item in items) else 0


def lines_for(item):
    head = "[%s] %s" % (item.state, item.name)
    if item.found:
        head += " " + item.found
    if item.state == OK:
        return [head]
    lines = [head + "（用于：%s）" % item.used_for]
    if item.install:
        lines.append("       装：" + item.install)
    return lines


def report(items):
    lines = []
    for title, chosen in (("必需", [i for i in items if i.required]), ("可选与本机不适用", [i for i in items if not i.required])):
        lines.append("== " + title)
        for item in chosen:
            lines += lines_for(item)
    lacking = [item.name for item in items if item.required and item.state != OK]
    lines.append("必需项没齐：" + "、".join(lacking) if lacking else "必需项齐了")
    return "\n".join(lines)


def main():
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    items = examine(Machine(), os.path.dirname(TOOLS))
    print(report(items))
    return exit_code(items)


if __name__ == "__main__":
    sys.exit(main())
