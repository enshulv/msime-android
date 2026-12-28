set -u
for n in 1 2 3 4; do
  bash gradlew fetchRobolectricRuntimes --console=plain > fetch.log 2>&1 && break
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
exit $green
