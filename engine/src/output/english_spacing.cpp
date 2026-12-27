#include "output/english_spacing.h"

#include "msime/utf8.h"

#include <string_view>

namespace msime {

std::string after_word(const std::string &text, const SessionOptions &options, bool spaced) {
    const bool english = spaced || options.mode == InputMode::English;
    if (!english || !options.english_commit_with_space || text.empty()) return text;
    constexpr std::string_view kClosed = "' \t\r\n";
    if (is_ascii_digit(text.front()) || kClosed.find(text.back()) != std::string_view::npos) return text;
    return text + " ";
}

} // namespace msime
