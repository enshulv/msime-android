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
    if (query.options.scheme != InputScheme::Quanpin || !query.resources.dictionary || !query.options.english_enabled ||
        !english || !english->loaded() || pinyin.empty()) {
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
    const bool grid_scheme = query.options.scheme != InputScheme::Quanpin &&
                             query.options.scheme != InputScheme::Shuangpin &&
                             query.options.scheme != InputScheme::Wubi && query.options.scheme != InputScheme::Zhuyin;
    if (!grid_scheme || !query.resources.dictionary || !query.options.english_enabled ||
        !query.options.nine_key_english || !english || !english->loaded() || query.raw.empty()) {
        return out;
    }
    const std::string &digits = query.raw;
    const auto &entries = index.entries(*english);
    auto it = std::lower_bound(entries.begin(), entries.end(), digits,
                               [](const auto &entry, const std::string &value) { return entry.first < value; });
    std::vector<const T9Index::Entry *> matches;
    for (; it != entries.end() && starts_with(it->first, digits); ++it) matches.push_back(&*it);
    std::sort(matches.begin(), matches.end(),
              [](const auto *a, const auto *b) { return a->second->weight > b->second->weight; });
    for (const auto *entry : matches) {
        double affinity = std::log10(static_cast<double>(entry->second->weight) + 1.0);
        out.push_back(Offer{entry->second->value, "", affinity, entry->second->key, entry->second->weight});
        if (out.size() >= kT9EnglishLimit) break;
    }
    return out;
}

} // namespace providers
} // namespace msime
