#!/bin/bash
# 在 emulator.sh 起的模拟器里装两个包并跑一项检查：run.sh <包目录> <voice|handwriting|stuck|stuck_update|stuck_recover|switch_race|rotate_blank> <结果目录> [脚本参数]
set -euo pipefail
apks=$1
adb="$ANDROID_HOME/platform-tools/adb"
"$adb" install --no-incremental -r -t "$apks/main.apk"
"$adb" install --no-incremental -r -t "$apks/other.apk"
check=$2 out=$3
shift 3
python3 -u "$(dirname "$0")/$check.py" --out "$out" "$@"
