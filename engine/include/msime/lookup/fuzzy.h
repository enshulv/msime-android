#pragma once

#include <cstdint>
#include <string>
#include <vector>

namespace msime {

// Bit assignments match the Windows/macOS settings so the same preference
// value can be stored in SharedPreferences.
enum FuzzyRule : uint32_t {
    kFuzzyZZh = 1u << 0,
    kFuzzyCCh = 1u << 1,
    kFuzzySSh = 1u << 2,
    kFuzzyNL = 1u << 3,
    kFuzzyFH = 1u << 4,
    kFuzzyRL = 1u << 5,
    kFuzzyAnAng = 1u << 6,
    kFuzzyEnEng = 1u << 7,
    kFuzzyInIng = 1u << 8,
    kFuzzyIanIang = 1u << 9,
    kFuzzyUanUang = 1u << 10,
};

// Returns every reading that `syllable` may stand for under `rules`, always
// including `syllable` itself. Mirrors the Windows fuzzy_syllables() rules:
// a partial spelling that can still grow into a real syllable is never fuzzed.
std::vector<std::string> fuzzy_syllables(const std::string &syllable, uint32_t rules);

// Expands a full syllable list into the cartesian product of fuzzy variants,
// capped at `limit` readings (original reading first).
std::vector<std::vector<std::string>> fuzzy_segment_variants(const std::vector<std::string> &segments, uint32_t rules,
                                                             size_t limit = 16);

// The 0.2 weight multiplier applied to candidates matched only through a
// fuzzy reading (Windows kFuzzyWeightRatio).
constexpr double kFuzzyWeightRatio = 0.2;

} // namespace msime
