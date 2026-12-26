#pragma once

#include "msime/types/grid_reading.h"
#include "msime/types/segment.h"

#include <string>
#include <vector>

namespace msime {

struct ZhuyinSyllable {
    std::string text; // bopomofo syllable, tone mark appended when present
    int raw_len = 0;  // number of ASCII keys consumed (tone key included)
    bool has_tone = false;
};

struct ZhuyinParse {
    std::vector<ZhuyinSyllable> syllables; // completed syllables
    std::string open;                      // unfinished trailing syllable (bopomofo)
    int open_raw_len = 0;
    // Display form: completed syllables + open syllable joined without spaces.
    std::string display() const {
        std::string out;
        for (const auto &syllable : syllables) out += syllable.text;
        out += open;
        return out;
    }
};

struct SpelledKeys {
    std::string spelling;
    int keys = 0;
};

struct Reading {
    enum class Kind { None, Pinyin, Syllables, Grid, Code, Zhuyin };

    Kind kind = Kind::None;
    std::string input;
    std::vector<std::vector<std::string>> syllables;
    std::string partial;
    std::string partial_spelling;
    std::vector<SpelledKeys> spelled;
    std::vector<std::string> zero_initials;
    int keys_per_syllable = 0;
    bool wildcard = false;
    bool with_pinyin = false;
    bool pinyin_first = false;
    ZhuyinParse zhuyin;
    std::vector<FixedSpan> fixed;
    GridReading grid;
};

} // namespace msime
