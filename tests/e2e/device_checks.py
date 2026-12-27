#!/usr/bin/env python3
"""横屏、键盘高度与窗口位置的设备验收。每项的每一步记 PASS、FAIL 或 SKIP，有 FAIL 时退出码非零。

    bash tests/e2e/emulator.sh python3 tests/e2e/device_checks.py --apk app-debug.apk --out build/device
    python3 tests/e2e/device_checks.py --connected -s <设备号> --yes --apk app-debug.apk --out build/device
"""
import argparse
import glob
import json
import os
import shutil
import signal
import subprocess
import sys
import traceback
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

import check_height  # noqa: E402
import check_panels  # noqa: E402
import check_position  # noqa: E402
import check_rotation  # noqa: E402
import device_probe  # noqa: E402
import driver  # noqa: E402
import run  # noqa: E402

CHECKS = {"panels": check_panels, "height": check_height, "position": check_position, "rotation": check_rotation}
CHINESE = "zh-CN"
BACKUP = "original-settings.json"
INTERRUPTS = ("SIGINT", "SIGTERM", "SIGHUP", "SIGBREAK")


def arguments(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--check", default="all", help=f"all, or a comma separated list of {', '.join(CHECKS)}")
    parser.add_argument("--rounds", type=int, default=5, help="how often position and rotation repeat")
    parser.add_argument("--apk", help="debug APK to install before running")
    parser.add_argument("--out", default="build/device", help="directory for records and screenshots")
    parser.add_argument("--adb", default=run.default_adb())
    parser.add_argument("-s", "--serial", default=os.environ.get("ANDROID_SERIAL"))
    parser.add_argument("--connected", action="store_true",
                        help="run on the device named with -s: wipes the debug package's data, restores settings after")
    parser.add_argument("--yes", action="store_true", help="with --connected: do what the printed plan says")
    args = parser.parse_args(argv)
    args.checks = list(CHECKS) if args.check == "all" else [name.strip() for name in args.check.split(",")]
    unknown = [name for name in args.checks if name not in CHECKS]
    if unknown:
        parser.error(f"unknown check: {', '.join(unknown)}")
    if args.rounds < 1:
        parser.error("--rounds must be at least 1")
    if args.connected and not args.serial:
        parser.error("--connected needs -s with the serial of the device")
    return args


def summary(records):
    by_status = {status: [r["name"] for r in records if r["status"] == status] for status in ("PASS", "FAIL", "SKIP")}
    notes = [f"NOTE {r['name']}: {note}" for r in records for note in r.get("notes", [])]
    line = (f"SUMMARY {len(by_status['PASS'])} passed, {len(by_status['FAIL'])} failed {by_status['FAIL']}, "
            f"{len(by_status['SKIP'])} skipped {by_status['SKIP']}")
    failed = bool(by_status["FAIL"]) or not by_status["PASS"]
    return "\n".join([*notes, line]), 1 if failed else 0


def connected_plan(serial, out):
    return f"""设备 {serial} 上会做这些：
- 覆盖安装开发版 {driver.PACKAGE}（原来没装的话跑完会留在手机上），清空它的设置和用户数据（学到的词、短语、
  剪贴板记录都会丢）；不碰别的应用的数据
- 把默认输入法换成开发版（其他输入法不停用），切换键盘几步在已启用的键盘之间切
- 改系统设置：旋转、插电亮屏、实体键盘时显示屏幕键盘
- 覆盖剪贴板内容；分屏一步会打开系统设置页
- 截图和开始之后的设备日志（含别的应用的日志）存到 {out}
改之前把原值写进 {out / BACKUP}；结束、出错或中断时改回原样，改不回的打印原值和命令。开发版的数据和剪贴板不恢复。"""


def aapt2():
    home = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT") or ""
    for folder in sorted(glob.glob(os.path.join(glob.escape(home), "build-tools", "*")), reverse=True):
        found = shutil.which("aapt2", path=folder) if home else None
        if found:
            return found
    return shutil.which("aapt2")


def require_debug_package(apk):
    tool = aapt2()
    if not tool:
        sys.exit("cannot tell which package the APK is without aapt2: set ANDROID_HOME to an SDK with build-tools")
    listed = subprocess.run([tool, "dump", "packagename", apk], capture_output=True, text=True, check=False)
    package = listed.stdout.strip()
    if listed.returncode != 0 or package != driver.PACKAGE:
        sys.exit(f"only the debug package {driver.PACKAGE} is checked, {apk} is {package or listed.stderr.strip()!r}")


def interrupt(number, frame):
    raise KeyboardInterrupt


def on_interrupts(handler):
    for name in INTERRUPTS:
        if hasattr(signal, name):
            signal.signal(getattr(signal, name), handler)


def adb_command(serial, command):
    return f'adb -s {serial} shell "{command}"'


def refuse_to_overwrite(backup):
    left = json.loads(backup.read_text(encoding="utf-8"))
    commands = [adb_command(left["serial"], device_probe.restore_command(*setting)) for setting in left["settings"]]
    sys.exit("\n".join([f"{backup} is left from a run that did not put {left['serial']} back. "
                        "Run these, then delete the file:", *commands]))


def back_up(device, serial, out):
    backup = out / BACKUP
    if backup.exists():
        refuse_to_overwrite(backup)
    saved = device_probe.save_device(device)
    backup.write_text(json.dumps({"serial": serial, "settings": saved}, ensure_ascii=False, indent=1),
                      encoding="utf-8")
    print(f"original values, also in {backup}:", flush=True)
    for space, key, value in saved:
        print(f"  {space} {key} = {value}", flush=True)
    return saved


def restore(probe, device, saved, out):
    on_interrupts(signal.SIG_IGN)
    try:
        probe.release_screen()
    except Exception as error:
        print(f"could not release the rotation lock: {error!r}", flush=True)
    failed = device_probe.restore_device(device, saved)
    for key, value, command in failed:
        print(f"NOT RESTORED {key}, it was {value!r}: {adb_command(probe.serial, command)}", flush=True)
    if not failed:
        (out / BACKUP).unlink(missing_ok=True)
    return failed


def prepare(device, args):
    if args.connected:
        locale = device.shell("getprop persist.sys.locale").strip() or device.shell("getprop ro.product.locale").strip()
        if not locale.startswith("zh"):
            sys.exit(f"the checks find buttons by their Chinese text: set the device to {CHINESE} (now {locale!r})")
        device.shell("svc power stayon true")
    else:
        device.become_root()
        driver.use_chinese(device)
        device.become_root()
        device.shell("svc power stayon true; settings put global window_animation_scale 0; "
                     "settings put global transition_animation_scale 0; settings put global animator_duration_scale 0")
        driver.settle(device)
    if args.apk:
        driver.install(device, "--no-incremental", "-r", "-t", str(Path(args.apk).resolve()))


def main():
    args = arguments()
    if not args.connected:
        driver.require_owned(args.serial, os.environ)
    out = Path(args.out).resolve()
    if args.connected:
        print(connected_plan(args.serial, out), flush=True)
        if not args.yes:
            print("没有 --yes，到此为止，什么都没做。", flush=True)
            return 2
    if args.apk:
        require_debug_package(str(Path(args.apk).resolve()))
    out.mkdir(parents=True, exist_ok=True)
    device = driver.Device(args.adb, args.serial)
    saved = back_up(device, args.serial, out)
    probe = device_probe.Probe(device, out, args.rounds, connected=args.connected)
    probe.serial = args.serial
    on_interrupts(interrupt)
    try:
        prepare(device, args)
        for name in args.checks:
            probe.check = name
            try:
                CHECKS[name].run(probe)
            except Exception as error:
                traceback.print_exc()
                probe.records.append({"name": f"{name}-aborted", "status": "FAIL", "error": repr(error)[:900]})
    finally:
        restore(probe, device, saved, out)
    line, code = summary(probe.records)
    print(line, "->", out, flush=True)
    return code


if __name__ == "__main__":
    sys.exit(main())
