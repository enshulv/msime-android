#pragma once

#include <cstddef>
#include <optional>
#include <string>
#include <string_view>
#include <vector>

namespace msime {

struct KanaSyllable {
    std::string kana;
    std::string spelling;
    size_t begin = 0;
    size_t end = 0;
    bool pending = false;
    bool boundary = false;
};

struct RomajiResult {
    std::string kana;
    std::string pending;
};

struct KanaSplit {
    std::string keys;
    size_t offset = 0;
};

std::string kana_spelling(std::string_view kana);
std::vector<KanaSyllable> parse_romaji(std::string_view keys);
RomajiResult romaji_to_hiragana(std::string_view keys);
std::vector<std::string> kana_starting_with(std::string_view pending);

size_t kana_unit_count(std::string_view keys);
KanaSplit split_kana(std::string_view keys, size_t unit);
std::string erase_kana_unit(std::string_view keys, size_t unit);

std::optional<std::string> hiragana_reading(std::string_view typed);
std::vector<std::string> hiragana_prefixes(std::string_view typed);

std::string hiragana_to_katakana(const std::string &hiragana);
std::string hiragana_to_halfwidth_katakana(const std::string &hiragana);

} // namespace msime
