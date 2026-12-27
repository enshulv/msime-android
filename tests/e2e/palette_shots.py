#!/usr/bin/env python3
"""各页面与键盘的浅色、深色、跟随壁纸与应用自己的颜色各拍一张。

    bash tests/e2e/emulator.sh python3 tests/e2e/palette_shots.py --apk app.apk --out results
"""
import argparse
import os
import sys
import time
import traceback
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

import driver  # noqa: E402

PAGES = (("home", "home.HomeActivity"), ("settings", "settings.SettingsActivity"),
         ("dictionary", "dictionary.DictionaryActivity"), ("statistics", "home.StatisticsActivity"),
         ("skins", "home.SkinsActivity"), ("ai-account", "online.AiAccountActivity"),
         ("toolbar", "home.ToolbarSettingsActivity"), ("backup", "home.BackupActivity"))


def shots(device, out, mode, colours):
    session = driver.Session(device, out, {} if colours == "wallpaper" else {"theme_auto": False})
    session.reset()
    device.shell(f"cmd uimode night {'yes' if mode == 'dark' else 'no'}")
    time.sleep(2)
    for name, activity in PAGES:
        device.shell(f"am start -W -f 0x10008000 -n {driver.PACKAGE}/app.msime.android.{activity}")
        time.sleep(3)
        session.shot(f"{name}-{mode}-{colours}")
    session.open("multiline")
    time.sleep(2)
    session.shot(f"keyboard-{mode}-{colours}")
    session.toolbar("menu")
    time.sleep(2)
    session.shot(f"menu-{mode}-{colours}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apk", required=True)
    parser.add_argument("--out", required=True)
    parser.add_argument("--adb", default="adb")
    parser.add_argument("-s", "--serial", default=os.environ.get("ANDROID_SERIAL"))
    args = parser.parse_args()
    driver.require_owned(args.serial, os.environ)
    out = Path(args.out).resolve()
    out.mkdir(parents=True, exist_ok=True)
    device = driver.Device(args.adb, args.serial)
    device.become_root()
    driver.use_chinese(device)
    device.become_root()
    device.shell("svc power stayon true; settings put global window_animation_scale 0; "
                 "settings put global transition_animation_scale 0; settings put global animator_duration_scale 0")
    driver.settle(device)
    device.adb("install", "--no-incremental", "-r", "-t", str(Path(args.apk).resolve()), timeout=600)
    failed = []
    for mode in ("light", "dark"):
        for colours in ("wallpaper", "own"):
            try:
                shots(device, out, mode, colours)
            except Exception:
                traceback.print_exc()
                failed.append(f"{mode}-{colours}")
    print(f"SUMMARY failed: {failed}", flush=True)
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
