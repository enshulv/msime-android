#!/bin/bash
cd "$(dirname "$0")/../.."; R=$PWD
one() { # name file expr
  local B=$R/build/m-$1; mkdir -p $B; cp -r engine app tests tools contracts $B/ ; (cd $B; rm -rf tests/red288; [ -n "$2" ] && sed -i -E "$3" $2; diff $R/$2 $2 2>/dev/null | head -4
  cmake -S tests -B b -DCMAKE_BUILD_TYPE= -DCMAKE_CXX_FLAGS=-O2 >/dev/null; cmake --build b --parallel 4 -- --no-print-directory -s 2>&1 | grep -E " error " | head
  ctest --test-dir b --parallel 4 -E "without_kenlm|generator|dictionary_tools" 2>&1 | grep -E "tests passed|Failed|SEGF|\(Fail" | head -20
  g++ -std=c++17 -O2 -DMSIME_ROOT="\"$R\"" -I$B/engine/include $R/tests/red288/probe.cpp $(find b -name libmsime_engine.a) $(find b -name libmsime_kenlm.a) -o p -lpthread 2>&1 | grep -E "error|undefined" | head
  for i in 1 2; do timeout 240 ./p $1 cache $i 120 | tail -25 & done; wait ); }
for m in "base||" "nouser|engine/src/lookup/learned_dictionary.h|s/return \(base_->contents\(\) << 32\) \+ user_revision_/return base_->contents()/" "frozen|engine/src/resources/dictionary.cpp|s/^    \+\+contents_;\$//"; do IFS='|' read -r n f e <<< "$m"; echo "== $n"; one "$n" "$f" "$e"; done
