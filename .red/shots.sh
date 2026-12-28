set -u
adb="$ANDROID_HOME/platform-tools/adb"
if [ "${1:-}" = --on-device ]; then
  cp .red/cases240.py tests/e2e/cases_240.py
  python3 -u tests/e2e/run.py --adb "$adb" --apk app/build/outputs/apk/debug/app-debug.apk --cases tests/e2e/cases_240.py --out build/shots 2>&1 | grep -E 'PASS|FAIL|ERROR|step|actual|expected' | head -50
  echo E2E-AFFECTED
  "$adb" uninstall app.msime.android.dev >/dev/null 2>&1
  python3 -u tests/e2e/run.py --adb "$adb" --apk app/build/outputs/apk/debug/app-debug.apk -k 'smoke*' -k 'longpress*' -k 'scheme*' -k 'insert-while*' -k 'traditional*' --out build/e2e 2>&1 | grep -E 'PASS|FAIL|ERROR|step|actual|expected' | head -90
  exit 0
fi
export E2E_IMAGE="system-images;android-34;default;x86_64" E2E_MEMORY=4096 E2E_CORES=4
sudo chmod a+rw /dev/kvm
yes | "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" "platform-tools" "emulator" "$E2E_IMAGE" >/dev/null
python3 -m pip install -q pillow >/dev/null 2>&1
bash gradlew testDebugUnitTest --tests "app.msime.android.service.*" --tests "app.msime.android.keyboard.*" --tests "app.msime.android.ime.*" --tests "app.msime.android.settings.*" --tests "app.msime.android.panels.*" --tests "app.msime.android.theme.*" --continue --console=plain > unit.log 2>&1; echo UNIT=$?; grep -E "FAILED|tests completed|^e: " unit.log | head -60
for f in app/build/test-results/testDebugUnitTest/*.xml; do grep -A4 "<failure" "$f" | head -8 | cut -c1-500; done | head -150
bash gradlew assembleDebug --console=plain > apk.log 2>&1 || { grep -E '^e: |FAIL' apk.log | head; exit 1; }
bash gradlew --stop >/dev/null 2>&1
export PYTHONDONTWRITEBYTECODE=1 E2E_EMULATOR_LOG=$PWD/emu.log
bash tests/e2e/emulator.sh bash .red/shots.sh --on-device
python3 - <<'PY'
import base64, io, pathlib
from PIL import Image
for p in sorted(pathlib.Path("build/shots").rglob("*.png")):
    if p.name == "end.png" or "warmup" in str(p):
        continue
    im = Image.open(p).convert("RGB")
    im = im.resize((im.width // 2, im.height // 2))
    out = io.BytesIO(); im.save(out, "PNG", optimize=True)
    text = base64.b64encode(out.getvalue()).decode()
    name = f"{p.parent.name}__{p.stem}"
    for i in range(0, len(text), 4000):
        print("SHOT", name, text[i:i + 4000])
PY
