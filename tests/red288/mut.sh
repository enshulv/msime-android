#!/bin/bash
cd "$(dirname "$0")/../.."; R=$PWD; B=$R/build/red288mut; mkdir -p $B
rm -rf $B/src; mkdir -p $B/src; cp -r engine app tests tools contracts $B/src/ 2>/dev/null; cd $B/src; rm -rf tests/red288
T="lookup.scattered_initials_test lookup.scattered_rate_test"
L=engine/src/lookup
cmake -S tests -B $B/b -DCMAKE_BUILD_TYPE= -DCMAKE_CXX_FLAGS=-O2 >/dev/null
OTHERS="lookup.neighbouring_key_sentence_test lookup.transposition_test lookup.correction_session_test lookup.tolerance_test"
all=$(ls tests/learning/*_test.cpp 2>/dev/null | xargs -n1 basename | sed 's/_test.cpp//' | grep -E "user|delete|forget" | sed 's/^/learning./;s/$/_test/' | tr '\n' ' ')
echo "learning targets: $all"
run() { cmake --build $B/b --parallel 6 --target $T $OTHERS -- --no-print-directory -s 2>&1 | grep -E "error" | head -5; for t in $T $OTHERS; do (cd $B/b && timeout 200 ./$t $B/src/app/src/main/assets/dict > $B/$t.out 2>&1; c=$?; echo "  $t exit $c $(grep -E 'typed|FAIL' $B/$t.out | sed 's/.*tests.//' | head -4 | tr '\n' ';')") & done; wait; }
echo "== base"; run
mut() { local name=$1 file=$2 expr=$3; cp $file $B/keep; sed -i -E "$expr" $file; if cmp -s $file $B/keep; then echo "== $name NOT APPLIED"; return; fi; echo "== $name: $(diff $B/keep $file | grep '^>' | head -2 | tr '\n' ' ')"; run; cp $B/keep $file; }
mut contents-ignores-user $L/learned_dictionary.h 's/return \(base_->contents\(\) << 32\) \+ user_revision_/return base_->contents()/'
mut contents-never-changes engine/src/resources/dictionary.cpp 's/^    \+\+contents_;$//'
mut one-blind-key $L/repair_lattice.h 's/kBlindRepairedKeys = 3/kBlindRepairedKeys = 1/'
mut two-touch-keys $L/repair_lattice.h 's/kRepairedKeys = 5/kRepairedKeys = 2/'
mut no-rewrites $L/repair_lattice.h 's/kRewrittenLetters = 2/kRewrittenLetters = 0/'
mut no-two-initials-guard $L/touch_sentence.cpp 's/if \(!abbreviates_on_purpose\(cuts.front\(\)\) \&\& !settled/if (!settled/'
mut no-huddle-cost $L/touch_sentence.cpp 's/kHuddledCost = 4.0/kHuddledCost = 0.0/'
mut huddle-cost-8 $L/touch_sentence.cpp 's/kHuddledCost = 4.0/kHuddledCost = 8.0/'
mut lone-cost-4 $L/touch_sentence.cpp 's/kLoneCost = 0.0/kLoneCost = 4.0/'
mut no-toward-word $L/touch_sentence.cpp 's/if \(spells_toward_a_word\(input, cuts, dict\)\) return std::nullopt;/;/'
mut landings-not-compared $L/repair_lattice.cpp 's/ \&\& same_landing\(touched\[kept\], landings_\[kept\]\)//'
mut no-spelling $L/touch_sentence.cpp 's/ \|\| best->reading->repaired\) row/) row/'
mut far-word-blocks $L/touch_sentence.cpp 's/const bool far_off = scattered/const bool far_off = false \&\& scattered/'
mut no-one-slip-guard $L/touch_sentence.cpp 's/ \&\&$/ \&\&/; s/^            !already_read_one_slip_away\(listed, input, dict\)\) \{/            (true || !already_read_one_slip_away(listed, input, dict))) {/'
