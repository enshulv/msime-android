#pragma once

#include <string>
#include <vector>

namespace msime {

struct Segment {
    std::string text;
    int syllables = 0;
    int raw = 0;
};

struct FixedSpan {
    int start = 0;
    int length = 0;
    std::string text;
};

inline std::string joined(const std::vector<Segment> &segments) {
    std::string out;
    for (const auto &segment : segments) out += segment.text;
    return out;
}

} // namespace msime
