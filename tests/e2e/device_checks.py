#!/usr/bin/env python3
"""横屏、键盘高度与窗口位置的设备验收。每项的每一步记 PASS、FAIL 或 SKIP，有 FAIL 时退出码非零。

    bash tests/e2e/emulator.sh python3 tests/e2e/device_checks.py --apk app-debug.apk --out build/device
    python3 tests/e2e/device_checks.py --connected -s <设备号> --apk app-debug.apk --out build/device
"""
import argparse
import os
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
    line = (f"SUMMARY {len(by_status['PASS'])} passed, {len(by_status['FAIL'])} failed {by_status['FAIL']}, "
            f"{len(by_status['SKIP'])} skipped {by_status['SKIP']}")
    failed = bool(by_status["FAIL"]) or not by_status["PASS"]
    return line, 1 if failed else 0


def prepare(device, args):
    if args.connected:
        locale = device.shell("getprop persist.sys.locale").strip() or device.shell("getprop ro.product.locale").strip()
        if not locale.startswith("zh"):
            sys.exit(f"the checks find buttons by their Chinese text: set the device to {CHINESE} (now {locale!r})")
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
    out.mkdir(parents=True, exist_ok=True)
    device = driver.Device(args.adb, args.serial)
    saved = device_probe.save_device(device)
    probe = device_probe.Probe(device, out, args.rounds)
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
        try:
            probe.release_screen()
            device_probe.restore_device(device, saved)
        except driver.Unreachable as error:
            print(error, flush=True)
    line, code = summary(probe.records)
    print(line, "->", out, flush=True)
    return code


if __name__ == "__main__":
    sys.exit(main())
