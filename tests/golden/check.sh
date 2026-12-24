#!/usr/bin/env bash
set -eu
replay=$1
dict=$2
out=$3
mode=${4:-check}
expected="$(cd "$(dirname "$0")" && pwd)/expected"
mkdir -p "$out" "$expected"
groups=$("$replay" --list)
pids=""
for group in $groups; do
    "$replay" "$group" "$dict" "$out/$group.user.dict" > "$out/$group.txt" &
    pids="$pids $!"
done
failed=0
for pid in $pids; do
    wait "$pid" || failed=1
done
[ "$failed" = 0 ] || { echo "golden: replay crashed"; exit 1; }
if [ "$mode" = --update ]; then
    for group in $groups; do cp "$out/$group.txt" "$expected/$group.txt"; done
    echo "golden: updated $(du -cb "$expected"/*.txt | tail -1 | cut -f1) bytes"
    exit 0
fi
for group in $groups; do
    if ! cmp -s "$expected/$group.txt" "$out/$group.txt"; then
        failed=1
        echo "golden: $group differs ($(diff "$expected/$group.txt" "$out/$group.txt" | grep -c '^>') lines)"
        diff "$expected/$group.txt" "$out/$group.txt" | head -12
    fi
done
[ "$failed" = 0 ] && echo "golden: all groups identical"
exit "$failed"
