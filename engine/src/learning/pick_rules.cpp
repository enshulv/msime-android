#include "learning/pick_rules.h"

#include "msime/types/scheme_traits.h"
#include "msime/utf8.h"

#include <string>

namespace msime {
namespace learning {

Policy policy_for(DictionaryKind kind, Policy pinyin, FrequencyMode japanese, FrequencyMode wubi) {
    if (kind == DictionaryKind::Japanese) pinyin.mode = japanese;
    if (kind == DictionaryKind::Wubi86 || kind == DictionaryKind::Wubi98 || kind == DictionaryKind::WubiNewCentury) {
        pinyin.mode = wubi;
    }
    return pinyin;
}

std::optional<PickedWord> personal_word(InputScheme scheme, const UserDictionary &user, const Candidate &candidate) {
    const SchemeTraits traits = traits_of(scheme);
    if (!traits.spells_pinyin || candidate.kind != DictionaryKind::Pinyin) return std::nullopt;
    const std::string &text = candidate.word.empty() ? candidate.text : candidate.word;
    const bool grid = traits.grid_keys;
    const Tally tally = candidate.source.traits().tally;
    if (tally == Tally::Never || (tally == Tally::GridOnly && !grid)) return std::nullopt;
    const UserWord *known = user.find(DictionaryKind::Pinyin, candidate.key, text);
    if (!grid && known && known->origin == Origin::Temporary && utf8_char_count(text) >= 3) {
        return std::nullopt;
    }
    return PickedWord{candidate.key, text};
}

} // namespace learning
} // namespace msime
