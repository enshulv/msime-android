#include "msime/learning/user_dictionary.h"
#include "msime/utf8.h"
#include "providers/providers.h"

#include <algorithm>
#include <cmath>
#include <unordered_set>

namespace msime {
namespace providers {

namespace {

constexpr size_t kShortestWholeWord = 2;
constexpr size_t kMixedEnglishLimit = 5;
constexpr size_t kT9EnglishLimit = 6;

std::vector<const WordItem *> chosen_words(const UserDictionary *user, const Dictionary &words,
                                           const std::string &letters) {
    std::vector<const WordItem *> out;
    if (!user || user->empty()) return out;
    for (const auto *chosen : user->lookup_prefix(letters, user->size())) {
        for (const auto *item : words.lookup(chosen->key)) {
            if (item->value == chosen->value) out.push_back(item);
        }
    }
    return out;
}

} // namespace

std::vector<Offer> english(const Query &query, const Spelling &spelling) {
    std::vector<Offer> out;
    const Dictionary *words = query.resources.english;
    const auto min_chars = static_cast<size_t>(query.options.cn_en_mixed_input_min_chars);
    if (!query.traits.mixes_english || !query.options.english_enabled || !words || !words->loaded() ||
        spelling.letters.empty()) {
        return out;
    }
    std::unordered_set<std::string> seen;
    const auto add = [&](const std::vector<const WordItem *> &items) {
        for (const auto *item : items) {
            if (out.size() >= kMixedEnglishLimit) return;
            if (seen.insert(item->value).second) out.push_back(Offer{item->value, "", 0, item->key, item->weight});
        }
    };
    if (spelling.letters.size() >= std::min(kShortestWholeWord, min_chars)) add(words->lookup(spelling.letters));
    add(chosen_words(query.resources.user, *words, spelling.letters));
    if (spelling.letters.size() >= min_chars) add(words->lookup_raw_prefix(spelling.letters, kMixedEnglishLimit * 2));
    return out;
}

std::vector<Offer> t9_english(const Query &query, T9Index &index) {
    std::vector<Offer> out;
    const Dictionary *english = query.resources.english;
    if (!query.options.mixed_candidates || !query.traits.grid_english || !query.resources.dictionary ||
        !query.options.english_enabled || !query.options.nine_key_english || !english || !english->loaded() ||
        query.composition.keys.empty()) {
        return out;
    }
    const std::string &digits = query.composition.keys;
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
