#!/bin/bash
# 在 emulator.sh 起的模拟器里装两个包并跑一项检查：run.sh <包目录> <voice|handwriting> <结果目录>
set -euo pipefail
apks=$1
adb="$ANDROID_HOME/platform-tools/adb"
"$adb" install --no-incremental -r -t "$apks/main.apk"
"$adb" install --no-incremental -r -t "$apks/other.apk"
python3 -u "$(dirname "$0")/$2.py" --out "$3"
