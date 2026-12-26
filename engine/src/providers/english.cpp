#include "learning/english_words.h"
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
constexpr size_t kT9EnglishLimit = 5;

std::vector<const WordItem *> chosen_words(const UserDictionary *user, const Dictionary &words,
                                           const std::string &letters) {
    std::vector<const WordItem *> out;
    if (!user) return out;
    for (const UserWord *chosen : user->with_prefix(DictionaryKind::English, letters)) {
        if (chosen->deleted || chosen->origin != learning::Origin::Learned) continue;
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
    const std::vector<const UserWord *> learned = query.resources.user
                                                      ? learning::english_words(*query.resources.user, spelling.letters)
                                                      : std::vector<const UserWord *>{};
    const auto add_learned = [&](bool exact) {
        for (const UserWord *word : learned) {
            if (out.size() >= kMixedEnglishLimit) return;
            if (exact && to_lower_ascii(word->value) != spelling.letters) continue;
            if (seen.insert(word->value).second) out.push_back(Offer{word->value, "", 0, word->key, 0});
        }
    };
    const bool completing = spelling.letters.size() >= min_chars;
    if (completing || spelling.letters.size() >= kShortestWholeWord) {
        add(words->lookup(spelling.letters));
        add_learned(true);
    }
    add(chosen_words(query.resources.user, *words, spelling.letters));
    if (!completing) return out;
    add(words->lookup_raw_prefix(spelling.letters, kMixedEnglishLimit * 2));
    add_learned(false);
    return out;
}

int32_t common_english_weight(const Query &query, T9Index &index) {
    const Dictionary *english = query.resources.english;
    return english && english->loaded() ? index.common_weight(*english) : 1;
}

std::vector<Offer> t9_english(const Query &query, T9Index &index, bool nothing_else) {
    std::vector<Offer> out;
    const Dictionary *english = query.resources.english;
    const SessionOptions &options = query.options;
    if (!query.traits.grid_keys || !english || !english->loaded() || query.composition.keys.empty()) return out;
    const bool mixing = options.mixed_candidates && options.english_enabled && options.nine_key_english &&
                        static_cast<int>(query.composition.keys.size()) >= options.cn_en_mixed_input_min_chars;
    if (!mixing && !nothing_else) return out;
    const KeyGrid grid = query.options.grid;
    std::string keys = query.composition.keys;
    std::string typed = query.composition.literal();
    keys.erase(std::remove(keys.begin(), keys.end(), '\''), keys.end());
    typed.erase(std::remove(typed.begin(), typed.end(), '\''), typed.end());
    const GridInput input = grid_input(grid, keys, typed);
    for (const auto *item : index.matches(*english, grid, input, kT9EnglishLimit)) {
        double affinity = std::log10(static_cast<double>(item->weight) + 1.0);
        out.push_back(Offer{item->value, "", affinity, item->key, item->weight});
    }
    return out;
}

} // namespace providers
} // namespace msime
