set -u
for n in 1 2 3 4; do
  bash gradlew fetchRobolectricRuntimes --console=plain > fetch.log 2>&1 && break
  grep -E "429|Could not|What went wrong" -A3 fetch.log | head -12
  sleep $((n * 60))
done
args=""
for c in $(cat .red/classes); do args="$args --tests *.$c"; done
set -f
bash gradlew testDebugUnitTest $args --continue --console=plain > green.log 2>&1
green=$?
set +f
grep -E "FAILED|BUILD|^e: |tests completed" green.log | head -80
for f in app/build/test-results/testDebugUnitTest/*.xml; do grep -A6 '<failure' "$f" | head -14 | cut -c1-600; done
echo GREEN=$green
x=app/build/test-results/testDebugUnitTest/TEST-app.msime.android.service.ServiceWiringContrastTest.xml
[ $green = 0 ] || gzip -9c $x | base64 -w 3000 | sed 's/^/WXML /'
git apply -R .red/main.patch || exit 9
sed -i "/NUMBER_PAGE/d" app/src/test/kotlin/app/msime/android/keyboard/KeyHitAreaTest.kt
rm app/src/test/kotlin/app/msime/android/service/TypingFeelServiceTest.kt app/src/test/kotlin/app/msime/android/keyboard/KeyboardLayoutsTest.kt
bash gradlew testDebugUnitTest --tests "*.HeldFeelServiceTest" --tests "*.KeyHitAreaTest" --continue --console=plain > red.log 2>&1
echo RED=$?
grep -E "FAILED|BUILD|^e: |tests completed" red.log | head -30
exit $green
