#pragma once

#include <cstdint>
#include <string>

namespace msime {

struct Offer {
    std::string text;
    std::string annotation;
    double affinity = 0;
    std::string key;
    int32_t weight = 0;
    bool beyond_typed = false;
};

} // namespace msime
