#pragma once

#include <cstdint>
#include <string>
#include <vector>

namespace msime {

struct LatinWord {
    std::string text;
    std::vector<std::string> units;
    bool whole_only = false;
    int64_t weight = 0;
};

std::vector<LatinWord> &latin_words();
void load_latin_words(const std::string &path);

} // namespace msime
