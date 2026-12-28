set -o pipefail
test -e /dev/kvm && sudo chmod a+rw /dev/kvm
yes | "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" platform-tools emulator "build-tools;34.0.0" "system-images;android-34;default;x86_64" >/dev/null
E2E_MEMORY=4096 E2E_CORES=4 bash tests/e2e/trial.sh build/trial-check 2>&1 | tee trial.out
code=$?
f=$(find build/trial-check/smoke -name '*spelling*.png' | head -1)
echo PNG-BEGIN; base64 "$f"; echo PNG-END
exit $code
