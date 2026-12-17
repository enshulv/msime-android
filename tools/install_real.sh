#!/usr/bin/env bash
# Installs the debug APK on a Xiaomi/HyperOS phone, auto-confirming MIUI's
# "USB安装提示" dialog, then enables and selects the dev IME.
set -e
cd "$(dirname "$0")/.."
ADB="${ANDROID_HOME:-$HOME/AndroidTools/android-sdk}/platform-tools/adb.exe"
[ -x "$ADB" ] || ADB=adb
APK=app/build/outputs/apk/debug/app-debug.apk
"$ADB" install -r "$APK" > /tmp/msime_install.log 2>&1 &
INSTALL_PID=$!
sleep 2.5
# MIUI AdbInstallActivity: "继续安装" button at 416,2971 on 1440x3200.
"$ADB" shell input tap 416 2971 || true
wait $INSTALL_PID || true
tail -2 /tmp/msime_install.log
"$ADB" shell ime enable app.msime.android.dev/app.msime.android.core.MsimeInputService || true
"$ADB" shell ime set app.msime.android.dev/app.msime.android.core.MsimeInputService || true
