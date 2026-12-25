#pragma once

#include <string>
#include <vector>

namespace msime {

struct JapaneseWord {
    std::string text;
    std::string reading;
    int consumed = 0;
};

struct JapaneseMatches {
    std::vector<JapaneseWord> best;
    std::vector<JapaneseWord> completions;
    std::vector<JapaneseWord> exact;
    std::vector<JapaneseWord> alternatives;
    std::vector<JapaneseWord> longer;
    std::vector<JapaneseWord> others;
    std::vector<JapaneseWord> prefixes;
    bool katakana_first = false;
};

struct JapaneseReading {
    std::vector<std::string> kana;
    std::vector<int> ends;
    std::vector<std::string> expansions;
    std::string keys;
    int consumed_all = 0;
};

} // namespace msime
