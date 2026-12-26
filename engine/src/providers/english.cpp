#include "msime/utf8.h"
#include "providers/providers.h"

#include <algorithm>
#include <cmath>

namespace msime {
namespace providers {

namespace {

constexpr size_t kPinyinEnglishLimit = 8;
constexpr size_t kT9EnglishLimit = 6;

} // namespace

std::vector<Offer> pinyin_english(const Query &query, const std::string &pinyin) {
    std::vector<Offer> out;
    const Dictionary *english = query.resources.english;
    if (!query.traits.mixes_english || !query.resources.dictionary || !query.options.english_enabled || !english ||
        !english->loaded() || pinyin.empty()) {
        return out;
    }
    for (char ch : pinyin) {
        if (!is_ascii_letter(ch)) return out;
    }
    for (const auto *item : english->lookup_raw_prefix(to_lower_ascii(pinyin), kPinyinEnglishLimit)) {
        double affinity = std::log10(static_cast<double>(std::max(item->weight, 0)) + 1.0);
        out.push_back(Offer{item->value, "", affinity, item->key, item->weight});
    }
    return out;
}

std::vector<Offer> t9_english(const Query &query, T9Index &index) {
    std::vector<Offer> out;
    const Dictionary *english = query.resources.english;
    if (!query.traits.grid_english || !query.resources.dictionary || !query.options.english_enabled ||
        !query.options.nine_key_english || !english || !english->loaded() || query.composition.keys.empty()) {
        return out;
    }
    for (const auto *item : index.matches(*english, query.composition.keys, kT9EnglishLimit)) {
        double affinity = std::log10(static_cast<double>(item->weight) + 1.0);
        out.push_back(Offer{item->value, "", affinity, item->key, item->weight});
    }
    return out;
}

} // namespace providers
} // namespace msime
