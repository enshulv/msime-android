#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")"
jobs=${JOBS:-4}
build=build/host
sanitize=OFF
if [ "${SANITIZE:-0}" = 1 ]; then
    build=build/sanitize
    sanitize=ON
fi
cmake -S . -B "$build" -DCMAKE_BUILD_TYPE= -DCMAKE_CXX_FLAGS=-O2 -DMSIME_SANITIZE="$sanitize" > /dev/null
cmake --build "$build" --parallel "$jobs" -- --no-print-directory -s
ctest --test-dir "$build" --parallel "$jobs" --output-on-failure
