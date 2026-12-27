#include "lookup/english_correction.h"

#include "lookup/phonex.h"
#include "msime/utf8.h"

#include <algorithm>
#include <numeric>
#include <tuple>

namespace msime {

namespace {

constexpr size_t kShortestWord = 4;
constexpr size_t kFurthest = 3;
constexpr size_t kMostCorrections = 4;

size_t letter_count(const std::string &text) {
    return static_cast<size_t>(std::count_if(text.begin(), text.end(), is_ascii_letter));
}

} // namespace

size_t edit_distance(std::string_view first, std::string_view second) {
    std::vector<size_t> row(second.size() + 1);
    std::iota(row.begin(), row.end(), size_t{0});
    for (size_t i = 1; i <= first.size(); ++i) {
        size_t diagonal = row[0];
        row[0] = i;
        for (size_t j = 1; j <= second.size(); ++j) {
            const size_t above = row[j];
            const size_t changed = diagonal + (first[i - 1] == second[j - 1] ? 0 : 1);
            row[j] = std::min({above + 1, row[j - 1] + 1, changed});
            diagonal = above;
        }
    }
    return row.back();
}

EnglishCorrector::EnglishCorrector(const std::vector<EnglishWord> &lexicon) {
    for (const auto &word : lexicon) {
        if (letter_count(word.text) >= kShortestWord) by_sound_[phonex(word.text)].push_back(word);
    }
}

std::vector<EnglishWord> EnglishCorrector::correct(std::string_view typed) const {
    const auto same_sound = by_sound_.find(phonex(typed));
    if (same_sound == by_sound_.end()) return {};
    const std::string lower = to_lower_ascii(typed);
    std::vector<std::pair<size_t, const EnglishWord *>> near;
    for (const auto &word : same_sound->second) {
        const size_t distance = edit_distance(lower, to_lower_ascii(word.text));
        if (distance <= kFurthest) near.emplace_back(distance, &word);
    }
    const size_t kept = std::min(near.size(), kMostCorrections);
    std::partial_sort(near.begin(), near.begin() + static_cast<std::ptrdiff_t>(kept), near.end(),
                      [](const auto &a, const auto &b) {
                          return std::tie(a.first, b.second->weight, a.second->text) <
                                 std::tie(b.first, a.second->weight, b.second->text);
                      });
    std::vector<EnglishWord> out;
    out.reserve(kept);
    for (size_t i = 0; i < kept; ++i) out.push_back(*near[i].second);
    return out;
}

} // namespace msime
