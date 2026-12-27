#pragma once

#include <algorithm>
#include <cstddef>
#include <string>
#include <vector>

namespace msime {

struct HelpcodeMark {
    size_t at = 0;
    std::string text;
    bool separated = false;
};

struct HelpcodeReading {
    std::string pinyin;
    std::vector<int> ends;
    std::vector<std::string> syllable_codes;
    std::vector<HelpcodeMark> marks;

    bool constrained() const {
        return std::any_of(syllable_codes.begin(), syllable_codes.end(),
                           [](const std::string &code) { return !code.empty(); });
    }
};

struct HelpcodeSplit {
    std::string code;
    bool prefer_second = false;
    bool takes_last_key = false;
    std::string shown;
    std::vector<HelpcodeReading> readings;
    std::vector<HelpcodeReading> literal;

    bool active() const { return !readings.empty(); }
    bool has_code() const {
        return !code.empty() || std::any_of(readings.begin(), readings.end(),
                                            [](const HelpcodeReading &reading) { return reading.constrained(); });
    }
};

} // namespace msime
