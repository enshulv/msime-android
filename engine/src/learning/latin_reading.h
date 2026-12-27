#pragma once

#include <cstddef>
#include <functional>
#include <optional>
#include <string>
#include <string_view>
#include <vector>

namespace msime {
namespace learning {

inline constexpr size_t kLongestReading = 250;

enum class LatinError { None, BadWord, Mismatch, Ambiguous, NoReading };

struct LatinReading {
    LatinError error = LatinError::None;
    std::string stored;
};

struct LatinImportLine {
    size_t number = 0;
    std::string word;
    std::string reading;
    std::optional<long long> weight;
};

using HanziReading = std::function<std::string(const std::string &hanzi)>;

LatinReading read_latin_word(const std::string &word, const std::string &typed);
LatinReading annotate_latin_word(const std::string &word, const HanziReading &reading_of);
std::vector<LatinImportLine> parse_latin_import(std::string_view content);
std::vector<int> ranked_weights(const std::vector<std::optional<long long>> &frequencies);
std::string export_latin_line(const std::string &word, const std::string &reading, long long weight);

} // namespace learning
} // namespace msime
