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
if [ "$#" -eq 0 ]; then
    cmake --build "$build" --parallel "$jobs" -- --no-print-directory -s
    ctest --test-dir "$build" --parallel "$jobs" --output-on-failure
else
    cmake --build "$build" --parallel "$jobs" --target "$@" -- --no-print-directory -s
    chosen=$(printf '%s|' "$@" | sed 's/\./\\./g')
    ctest --test-dir "$build" --parallel "$jobs" --output-on-failure -R "^(${chosen%|})\$" --no-tests=error
fi
