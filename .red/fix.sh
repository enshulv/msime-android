set -u
adb="$ANDROID_HOME/platform-tools/adb"
if [ "${1:-}" = --on-device ]; then
  python3 -u tests/e2e/run.py --adb "$adb" --apk app/build/outputs/apk/debug/app-debug.apk -k smoke-partial-select -k scheme-shuangpin -k insert-while-composing-long-press -k smoke-leaving-for-another-field -k smoke-pinyin -k smoke-hardware* --out build/e2e 2>&1 | grep -E 'PASS|FAIL|ERROR|step|actual|expected' | head -40
  exit 0
fi
export E2E_IMAGE="system-images;android-34;default;x86_64" E2E_MEMORY=4096 E2E_CORES=4
sudo chmod a+rw /dev/kvm
yes | "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" "platform-tools" "emulator" "$E2E_IMAGE" >/dev/null
bash gradlew testDebugUnitTest --tests "*.KeyFaceFontScaleTest" --tests "*.HardwareKeyboardTest" --tests "*.PinyinPreeditStyleTest" --tests "*.LeavingContrastTest" --tests "*.ServiceWiringContrastTest" --continue --console=plain > unit.log 2>&1; echo UNIT=$?; grep -E "FAILED|tests completed|^e: " unit.log | head -20
for f in app/build/test-results/testDebugUnitTest/*.xml; do grep -A4 "<failure" "$f" | head -6 | cut -c1-900; done | head -60
bash gradlew assembleDebug --console=plain > apk.log 2>&1 || { grep -E '^e: |FAIL' apk.log | head; exit 1; }
bash gradlew --stop >/dev/null 2>&1
export PYTHONDONTWRITEBYTECODE=1 E2E_EMULATOR_LOG=$PWD/emu.log
bash tests/e2e/emulator.sh bash .red/fix.sh --on-device
