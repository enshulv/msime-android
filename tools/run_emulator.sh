#!/usr/bin/env bash
# Builds the debug APK, boots the x86_64 emulator (headless), installs the app
# and enables the IME. Requires ANDROID_HOME pointing at the SDK (with
# emulator + system-images;android-34;default;x86_64 installed).
set -e
cd "$(dirname "$0")/.."
SDK="${ANDROID_HOME:-$HOME/AndroidTools/android-sdk}"
ADB="$SDK/platform-tools/adb.exe"
[ -x "$ADB" ] || ADB="$SDK/platform-tools/adb"
[ -x "$ADB" ] || ADB="$SDK/platform-tools/adb"

bash gradlew assembleDebug
"$ADB" start-server
"$ADB" devices | grep -q "emulator-" || "$SDK/emulator/emulator" -avd msime_test \
    -no-window -gpu swiftshader_indirect -no-audio -no-boot-anim -no-snapshot -memory 3072 &

"$ADB" wait-for-device
until [ "$("$ADB" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ]; do sleep 2; done

"$ADB" install -r app/build/outputs/apk/debug/app-debug.apk
"$ADB" shell ime enable app.msime.android.dev/app.msime.android.core.MsimeInputService
"$ADB" shell ime set app.msime.android.dev/app.msime.android.core.MsimeInputService
"$ADB" shell am start -n app.msime.android.dev/app.msime.android.home.HomeActivity
echo "Ready. Tap the EditText in the app to bring up the keyboard."
echo "Screenshot: $ADB exec-out screencap -p > screen.png"
