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

class SuperJianpinMode : public LocalMode {
  public:
    SuperJianpinMode() : LocalMode('J', &SchemeTraits::shuangpin_codes, &SessionOptions::jianpin_mode) {}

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
        for (const WordItem *item : dictionary->lookup_jp(letters)) {
            if (out.size() >= limit) break;
            if (!has_initials(item->key, initials)) continue;
            offer(query, out, item->value, source::kSuperJianpin);
            out.back().key = item->key;
        }
    }
};

} // namespace

std::unique_ptr<Mode> make_super_jianpin_mode() {
    return std::make_unique<SuperJianpinMode>();
}

} // namespace msime
