set -u
adb="$ANDROID_HOME/platform-tools/adb"
if [ "${1:-}" = --on-device ]; then
  for side in before after; do
    "$adb" uninstall app.msime.android.dev >/dev/null 2>&1
    python3 -u tests/e2e/run.py --adb "$adb" --apk ".red/$side.apk" --cases "$PWD/.red/shot_cases.py" --out "build/shots/$side" 2>&1 | grep -E 'PASS|FAIL|ERROR|step|actual' | head -40
  done
  cp .red/shot_cases.py /dev/null
  echo E2E-AFFECTED
  "$adb" uninstall app.msime.android.dev >/dev/null 2>&1
  python3 -u tests/e2e/run.py --adb "$adb" --apk .red/after.apk -k 'longpress*' -k smoke-panels -k candidates-expanded-delete-close -k swipe-letter-symbol --out build/e2e 2>&1 | grep -vE '^\s*$' | head -60
  exit 0
fi
export E2E_IMAGE="system-images;android-34;default;x86_64" E2E_MEMORY=4096 E2E_CORES=4
sudo chmod a+rw /dev/kvm
yes | "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" "platform-tools" "emulator" "$E2E_IMAGE" >/dev/null
python3 -m pip install -q pillow >/dev/null 2>&1
bash gradlew testDebugUnitTest --tests "*.LongPressMarkTest" --tests "*.MarkKeyFaceServiceTest" --tests "*.KeyHitAreaTest" --tests "*.TypingFeelServiceTest" --tests "*.JapaneseServiceTest" --continue --console=plain > unit.log 2>&1; echo UNIT=$?; grep -E "FAILED|tests completed" unit.log | head -20
bash gradlew assembleDebug --console=plain > apk.log 2>&1 || { grep -E '^e: |FAIL' apk.log | head; exit 1; }
cp app/build/outputs/apk/debug/app-debug.apk .red/after.apk
git apply -R .red/main.patch || exit 9
bash gradlew assembleDebug --console=plain > apk0.log 2>&1 || { grep -E '^e: |FAIL' apk0.log | head; exit 1; }
cp app/build/outputs/apk/debug/app-debug.apk .red/before.apk
git apply .red/main.patch
bash gradlew --stop >/dev/null 2>&1
export PYTHONDONTWRITEBYTECODE=1 E2E_EMULATOR_LOG=$PWD/emu.log
bash tests/e2e/emulator.sh bash .red/shots.sh --on-device
python3 - <<'PY'
import base64, io, pathlib
from PIL import Image
for side in ("before", "after"):
    for p in sorted(pathlib.Path("build/shots", side).rglob("*.png")):
        if p.name == "end.png" or "warmup" in str(p):
            continue
        im = Image.open(p).convert("RGB")
        im = im.crop((0, im.height * 2 // 5, im.width, im.height))
        im = im.resize((im.width // 2, im.height // 2))
        out = io.BytesIO(); im.save(out, "PNG", optimize=True)
        text = base64.b64encode(out.getvalue()).decode()
        name = f"{side}__{p.parent.name}__{p.stem}"
        for i in range(0, len(text), 4000):
            print("SHOT", name, text[i:i + 4000])
PY
