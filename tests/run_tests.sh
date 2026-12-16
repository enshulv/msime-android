#!/usr/bin/env bash
# Builds and runs the host-side engine tests with g++ (no Android SDK needed).
set -e
cd "$(dirname "$0")"
mkdir -p build
EXTRA=""
case "$(uname -s)" in
  MINGW*|MSYS*|CYGWIN*) EXTRA="-static-libstdc++ -static-libgcc" ;;
esac
# shellcheck disable=SC2086
g++ -std=c++17 -O2 $EXTRA -I ../engine/include test_engine.cpp ../engine/src/*.cpp -o build/test_engine
./build/test_engine ../app/src/main/assets/dict
