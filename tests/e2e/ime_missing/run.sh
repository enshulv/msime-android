#!/bin/bash
# 在 emulator.sh 起的模拟器里装三个包并开始循环。第二个参数起交给 loop.py。
set -euo pipefail
apks=$1
shift
adb="$ANDROID_HOME/platform-tools/adb"
for apk in page main before; do
  "$adb" install --no-incremental -r -t "$apks/$apk.apk"
done
system=$("$adb" shell ime list -a -s | tr -d '\r' | grep -E '^com\.(google\.)?android\.inputmethod\.latin/' | head -n 1 | cut -d/ -f1)
[ -n "$system" ] || { echo "no system keyboard among:"; "$adb" shell ime list -a -s; exit 1; }
python3 -u "$(dirname "$0")/loop.py" --adb "$adb" \
  --ime app.msime.android --ime app.msime.android.before --ime "$system" "$@"
