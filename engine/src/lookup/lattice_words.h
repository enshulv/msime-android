#pragma once

#include "msime/resources/dictionary.h"
#include "msime/syllables.h"
#include "msime/utf8.h"

#include <algorithm>
#include <cmath>
#include <string>

namespace msime {

inline constexpr size_t kLongestSyllable = 6;
inline constexpr double kLatticeSyllableBonus = 2.0;
inline constexpr double kLatticeWordCost = 9.0;

inline bool spoken_syllable(const std::string &piece) {
    return piece.find_first_of("aeiouv") != std::string::npos && is_complete_syllable(piece);
}

inline double lattice_word_score(const WordItem &item) {
    return std::log10(std::max(item.sentence_weight(), 0.0) + 1.0) +
           kLatticeSyllableBonus * static_cast<double>(utf8_char_count(item.value)) - kLatticeWordCost;
}

} // namespace msime
