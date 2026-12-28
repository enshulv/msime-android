#!/bin/bash
set -u
here=$(cd "$(dirname "$0")" && pwd)
root=$(cd "$here/../.." && pwd)
export PYTHONDONTWRITEBYTECODE=1
if [ "${1:-}" = --on-device ]; then
  python3 -u "$here/run.py" --adb "$ANDROID_HOME/platform-tools/adb" \
    --apk "$root/app/build/outputs/apk/debug/app-debug.apk" --cases "$here/${WALK_CASES:-cases_walk.py}" --out "$root/build/walk" || true
  exit 0
fi
export ANDROID_HOME=${ANDROID_HOME:-$ANDROID_SDK_ROOT}
test -e /dev/kvm && sudo chmod a+rw /dev/kvm
yes | "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" "platform-tools" "emulator" "system-images;android-34;default;x86_64" >/dev/null
cd "$root"
bash gradlew assembleDebug --console=plain || exit 1
bash gradlew --stop || true
E2E_IMAGE="system-images;android-34;default;x86_64" E2E_MEMORY=4096 E2E_CORES=4 E2E_EMULATOR_LOG="$root/build/emulator.log" \
  bash "$here/emulator.sh" bash "$here/walk.sh" --on-device
for png in "$root"/build/walk/*/*.png; do
  name=$(basename "$(dirname "$png")")__$(basename "$png" .png)
  convert "$png" -resize 40% -quality 55 /tmp/shot.jpg
  echo "SHOT $name"
  base64 -w 4000 /tmp/shot.jpg
  echo "ENDSHOT"
done
