#pragma once

#include "msime/types/ranked_sentence.h"

#include <cstddef>
#include <cstdint>
#include <functional>
#include <string>
#include <vector>

namespace msime {

struct Syllable {
    std::string text;
    bool complete = false;
};

using SentenceChoices = std::function<std::vector<RankedSentence>(size_t limit)>;

struct CompositionReading {
    std::vector<Syllable> syllables;
    bool helpcode = false;
    bool taken_by_mode = false;
    uint64_t version = 0;
    std::string kana{};
    std::string grid_slot{};
    char mode = '\0';
    SentenceChoices sentences{};
};

} // namespace msime
