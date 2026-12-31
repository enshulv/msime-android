#pragma once

#include <cstddef>
#include <string>
#include <unordered_map>
#include <vector>

namespace msime {

struct CodeBook {
    std::unordered_map<std::string, std::vector<std::string>> syllables;
    std::string keys;
    size_t width = 0;
};

} // namespace msime
