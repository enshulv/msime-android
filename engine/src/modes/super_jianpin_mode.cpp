#include "learning/local_order.h"
#include "modes/local_mode.h"

#include "msime/shuangpin/tables.h"
#include "msime/syllables.h"
#include "msime/utf8.h"

namespace msime {

namespace {

constexpr size_t kOneLetterLimit = 24;
constexpr size_t kLimit = 100;

std::string initial_of(const std::string &syllable) {
    for (const char *digraph : {"zh", "ch", "sh"}) {
        if (starts_with(syllable, digraph)) return digraph;
    }
    return syllable.substr(0, 1);
}

std::string initial_on(const ShuangpinProfile &profile, char key) {
    for (const auto &[initial, on] : profile.initials) {
        if (initial.size() > 1 && on == std::string(1, key)) return initial;
    }
    return std::string(1, key);
}

bool has_initials(const std::string &key, const std::vector<std::string> &initials) {
    const Segments syllables = split_key(key);
    if (syllables.size() != initials.size()) return false;
    for (size_t i = 0; i < syllables.size(); ++i) {
        if (initial_of(syllables[i]) != initials[i]) return false;
    }
    return true;
}

void place_learned(const Query &query, const UserDictionary &user, std::vector<Candidate> &out) {
    std::vector<std::pair<int, size_t>> places;
    for (const auto &fix : user.fixed({DictionaryKind::Pinyin, query.composition.keys})) {
        for (size_t i = 0; i < out.size(); ++i) {
            if (fix.position > 0 && out[i].key == fix.key && out[i].text == fix.text) {
                places.emplace_back(static_cast<int>(fix.position), i);
            }
        }
    }
    learning::place_fixed(out, std::move(places));
}

class SuperJianpinMode : public LocalMode {
  public:
    SuperJianpinMode()
        : LocalMode(Guide::SuperJianpin, &SchemeTraits::shuangpin_codes, &SessionOptions::jianpin_mode) {}

  protected:
    void find(const Query &query, std::string_view code, std::vector<Candidate> &out) const override {
        const Dictionary *dictionary = query.resources.dictionary;
        if (!dictionary) return;
        const ShuangpinProfile &profile = shuangpin_profile(query.options.shuangpin);
        std::vector<std::string> initials;
        std::string letters;
        for (char key : code) {
            initials.push_back(initial_on(profile, key));
            letters += initials.back().front();
        }
        const size_t limit = code.size() == 1 ? kOneLetterLimit : kLimit;
        const UserDictionary *user = query.resources.user;
        std::vector<std::pair<int64_t, const WordItem *>> ranked;
        for (const WordItem *item : dictionary->lookup_jp(letters)) {
            if (!has_initials(item->key, initials)) continue;
            if (user && user->deleted(DictionaryKind::Pinyin, item->key, item->value)) continue;
            const int64_t weight = user ? user->effective(DictionaryKind::Pinyin, item->key, item->value, item->weight)
                                        : int64_t{item->weight} * learning::kWeightUnit;
            ranked.emplace_back(weight, item);
        }
        std::stable_sort(ranked.begin(), ranked.end(), [](const auto &a, const auto &b) { return a.first > b.first; });
        for (const auto &entry : ranked) {
            if (out.size() >= limit) break;
            Candidate *added = offer(query, out, entry.second->value, Source::SuperJianpin);
            if (!added) continue;
            added->key = entry.second->key;
            added->weight = entry.second->weight;
        }
        if (user) place_learned(query, *user, out);
    }
};

} // namespace

std::unique_ptr<Mode> make_super_jianpin_mode() {
    return std::make_unique<SuperJianpinMode>();
}

} // namespace msime
