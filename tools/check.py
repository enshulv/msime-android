#!/usr/bin/env python3
import argparse
import os
import sys

sys.dont_write_bytecode = True

if sys.version_info < (3, 11):
    if "--hook" in sys.argv:
        sys.exit(0)
    sys.exit("tools/check.py 需要 Python 3.11 以上，当前是 %s" % sys.version.split()[0])

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

from checks import run_checks  # noqa: E402
from checks.hook import edited_files  # noqa: E402


def main():
    for stream in (sys.stdout, sys.stderr):
        stream.reconfigure(encoding="utf-8", errors="replace")
    parser = argparse.ArgumentParser(description="仓库结构、契约、资源、机密、文档检查")
    parser.add_argument("--base", help="加查相对这个引用的改动")
    parser.add_argument("--hook", action="store_true", help="从 stdin 读 hook JSON，只查涉及的文件")
    parser.add_argument("--root", default=os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
    options = parser.parse_args()
    if options.hook:
        return hook(options.root)
    report = run_checks(options.root, base=options.base)
    for note in report.notes:
        print("提示：" + note)
    for finding in report.findings:
        print(finding)
    print("检查%s" % ("没过：%d 处" % len(report.findings) if report.findings else "通过"))
    return 1 if report.findings else 0


def hook(root):
    try:
        files = edited_files(sys.stdin.buffer.read().decode("utf-8"), root)
        if not files:
            return 0
        findings = run_checks(root, files=files).findings
    except Exception:
        return 0
    findings = [f for f in findings if f.path in files or f.path.startswith("contracts/")]
    for finding in findings:
        print(finding, file=sys.stderr)
    return 2 if findings else 0


if __name__ == "__main__":
    sys.exit(main())
