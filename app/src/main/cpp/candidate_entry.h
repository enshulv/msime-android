#pragma once

#include <string>
#include <string_view>
#include <vector>

namespace msime {

inline void append_candidate_fields(std::vector<std::string> &fields, std::string_view text,
                                    std::string_view annotation, std::string_view source, int consumed, bool marked) {
    fields.emplace_back(text);
    fields.emplace_back(annotation);
    fields.emplace_back(source);
    fields.push_back(std::to_string(consumed));
    fields.emplace_back(marked ? "1" : "0");
}

} // namespace msime
