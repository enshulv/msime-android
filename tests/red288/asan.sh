#!/bin/bash
cd "$(dirname "$0")/../.."; R=$PWD; W=$R/build/red288; mkdir -p $W/asan
F="-O1 -g -fsanitize=address,undefined -fno-sanitize-recover=all -fno-omit-frame-pointer"
cmake -S engine -B $W/asan/b -DCMAKE_BUILD_TYPE= "-DCMAKE_CXX_FLAGS=$F" >/dev/null && cmake --build $W/asan/b --parallel 6 -- -s --no-print-directory 2>&1 | tail -5
g++ -std=c++17 $F -DMSIME_ROOT="\"$R\"" -Iengine/include tests/red288/probe.cpp $W/asan/b/libmsime_engine.a $(find $W/asan/b -name libmsime_kenlm.a) -o $W/asan/p -lpthread 2>&1 | grep -E "error|undefined" | head
bash tests/red288/run.sh none.sh; cd $W; for i in 1 2 3 4 5; do (timeout 420 $W/asan/p a$i crash $i 120 > asan$i.log 2>&1; echo "seed $i exit $?"; tail -30 asan$i.log) & done; wait
for n in old new; do [ -x $W/$n/p ] && $W/$n/p $n neural; done
for i in 11 12 13 14; do timeout 200 $W/new/p new crash $i 1500 & done; wait; echo done
