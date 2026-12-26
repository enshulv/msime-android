cd tests
cmake -S . -B build/probe -DCMAKE_BUILD_TYPE= -DCMAKE_CXX_FLAGS=-O2 >/dev/null
cmake --build build/probe --parallel 8 -- -s
cd build/probe
sed -i 's|if (!same) std::printf|std::printf|' ../../providers/mix_matrix_test.cpp
cmake --build . --parallel 8 --target providers.mix_matrix_test -- -s
echo "@@@@ providers.mix_matrix_test"; ./providers.mix_matrix_test ../../../app/src/main/assets/dict; echo "exit $?"
bash ../../golden/check.sh ./golden_replay ../../../app/src/main/assets/dict golden-out
for f in golden-out/*.txt; do echo "@@@@ golden/$(basename $f)"; cat $f; done
echo "@@@@ ctest"; ctest -j 8 2>&1 | tail -30
echo "@@@@ end"
