import os
import shlex
import shutil
import stat
import subprocess
import tempfile

COPIED = ("engine", "tests", "tools", "contracts", "app/src/main/assets", "app/src/main/java", "app/src/main/cpp",
          "app/src/test/resources", "app/build.gradle.kts", "licenses", "LICENSE", "NOTICE.md")


def copy_tree(root, destination, parts=COPIED):
    ignore = shutil.ignore_patterns("build", ".cxx", ".gradle", "__pycache__")
    for part in parts:
        source, target = os.path.join(root, part), os.path.join(destination, part)
        if os.path.isdir(source):
            shutil.copytree(source, target, ignore=ignore, dirs_exist_ok=True)
        elif os.path.isfile(source):
            os.makedirs(os.path.dirname(target), exist_ok=True)
            shutil.copy2(source, target)


def run_tests(tree, flags="", extra_environment=None, targets=()):
    shell = shutil.which("bash")
    compiler = shutil.which("g++")
    if not shell or not compiler:
        raise SystemExit("缺少 %s。安装：Debian/Ubuntu 用 sudo apt install g++ bash，macOS 用 xcode-select --install，"
                         "Windows 在 WSL 里跑" % ("bash" if not shell else "g++"))
    with tempfile.TemporaryDirectory(prefix="msime-shim-") as shim:
        failed = os.path.join(shim, "compile-failed")
        wrapper = os.path.join(shim, "g++")
        with open(wrapper, "w", encoding="utf-8", newline="\n") as handle:
            handle.write("#!/bin/sh\n%s \"$@\" %s\ncode=$?\n[ $code -eq 0 ] || : > %s\nexit $code\n"
                         % (shlex.quote(compiler.replace("\\", "/")), flags, shlex.quote(failed.replace("\\", "/"))))
        os.chmod(wrapper, os.stat(wrapper).st_mode | stat.S_IEXEC)
        environment = dict(os.environ, PATH=shim + os.pathsep + os.environ["PATH"], CXX=wrapper.replace("\\", "/"),
                           CXXFLAGS=flags, **(extra_environment or {}))
        result = subprocess.run([shell, "tests/run_tests.sh", *targets], cwd=tree, env=environment,
                                capture_output=True)
        output = (result.stdout + result.stderr).decode("utf-8", "replace")
        return result.returncode, output, os.path.exists(failed)
