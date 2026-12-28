#pragma once

#include <string>
#include <string_view>

namespace msime {
namespace learning {

inline std::string marks_of_pack(std::string_view pack) {
    return "pack:" + std::string(pack) + ':';
}

inline std::string pack_marks_in(const std::string &format) {
    if (format.rfind("pack:", 0) != 0) return {};
    return format.substr(0, format.rfind(':') + 1);
}

inline std::string retired_mark(const std::string &format) {
    return "gone-" + format;
}

} // namespace learning
} // namespace msime
