#pragma once

#include <cstdint>
#include <functional>
#include <optional>
#include <string>
#include <utility>
#include <vector>

namespace msime {
namespace learning {

using PinyinReadings = std::function<std::vector<std::pair<std::string, int64_t>>(const std::string &text)>;
using WubiCodes = std::function<std::vector<std::string>(const std::string &character)>;

bool is_han_only(const std::string &word);
std::optional<std::string> annotate_pinyin(const std::string &word, const PinyinReadings &readings_of);
std::optional<std::string> compose_wubi(const std::string &word, const WubiCodes &codes_of);

} // namespace learning
} // namespace msime
