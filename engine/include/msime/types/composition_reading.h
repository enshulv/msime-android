#pragma once

#include <cstdint>
#include <string>
#include <vector>

namespace msime {

struct Syllable {
    std::string text;
    bool complete = false;
};

struct CompositionReading {
    std::vector<Syllable> syllables;
    bool helpcode = false;
    bool taken_by_mode = false;
    uint64_t version = 0;
};

} // namespace msime
