#pragma once

#include <string>
#include <string_view>

namespace msime {

inline std::string candidate_entry(std::string_view text, std::string_view annotation, std::string_view source,
                                   int consumed) {
    std::string entry(text);
    entry += '\x1f';
    entry += annotation;
    entry += '\x1f';
    entry += source;
    entry += '\x1f';
    entry += std::to_string(consumed);
    return entry;
}

} // namespace msime
