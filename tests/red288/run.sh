#!/bin/bash
cd "$(dirname "$0")/../.."; R=$PWD; W=$R/build/red288; mkdir -p $W/old $W/new
[ -d $W/old/engine ] || { cp -r engine $W/old/engine; (cd $W/old && patch -p1 -s < $R/tests/red288/old.patch) || exit 3; }
ln -sfn $R/engine $W/new/engine
for n in old new; do ( cmake -S $W/$n/engine -B $W/$n/b -DCMAKE_BUILD_TYPE= -DCMAKE_CXX_FLAGS=-O2 >/dev/null && cmake --build $W/$n/b --parallel 4 -- -s --no-print-directory 2>&1 | tail -5
 g++ -std=c++17 -O2 -DMSIME_ROOT="\"$R\"" -I$W/$n/engine/include tests/red288/probe.cpp $W/$n/b/libmsime_engine.a $(find $W/$n/b -name libmsime_kenlm.a) -o $W/$n/p -lpthread 2>&1 | grep -E "error|undefined" | head ) & done; wait
ls -l $W/old/p $W/new/p || exit 4
cd $W; export LC_ALL=C.UTF-8
bash $R/tests/red288/${1:-jobs.sh} $W $R
