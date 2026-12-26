#!/bin/bash
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
root=$(cd "$here/../.." && pwd)

if [ "${1:-}" = --on-device ]; then
  shift
  exec python3 -u "$here/ui_audit.py" --adb "$ANDROID_HOME/platform-tools/adb" "$@"
fi

export ANDROID_HOME=${ANDROID_HOME:-${ANDROID_SDK_ROOT:?set ANDROID_HOME to the Android SDK}}
export PYTHONDONTWRITEBYTECODE=1
out=${1:-$root/build/ui-audit}
[ $# -eq 0 ] || shift
mkdir -p "$out"
out=$(cd "$out" && pwd)
(cd "$root" && bash gradlew assembleDebug --console=plain && bash gradlew --stop)
export E2E_EMULATOR_LOG=${E2E_EMULATOR_LOG:-$out.emulator.log}
bash "$here/emulator.sh" bash "$here/ui_audit.sh" --on-device \
  --apk "$root/app/build/outputs/apk/debug/app-debug.apk" --out "$out" --emit "$@"
