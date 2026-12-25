#pragma once

#include <cstdint>
#include <string>
#include <string_view>
#include <vector>

namespace msime {

// Decode one UTF-8 code point at `pos`, advancing it. Returns 0xFFFD on error.
uint32_t utf8_next(std::string_view text, size_t &pos);
std::u32string utf8_to_utf32(std::string_view text);
std::string utf32_to_utf8(const std::u32string &text);
std::u16string utf8_to_utf16(std::string_view text);
std::string utf16_to_utf8(std::u16string_view text);

size_t utf8_char_count(std::string_view text);
std::string utf8_take_first(std::string_view text, size_t count);
std::string utf8_drop_first(std::string_view text, size_t count);
std::string utf8_last_chars(std::string_view text, size_t count);

bool is_plain_text(std::string_view text);

bool is_han(uint32_t cp);
bool is_ascii_letter(char ch);
bool is_ascii_digit(char ch);
std::string to_lower_ascii(std::string_view text);
std::string to_upper_ascii(std::string_view text);

std::vector<std::string> split(std::string_view text, char delimiter);
std::string join(const std::vector<std::string> &parts, std::string_view delimiter);
bool starts_with(std::string_view text, std::string_view prefix);
bool ends_with(std::string_view text, std::string_view suffix);

} // namespace msime
