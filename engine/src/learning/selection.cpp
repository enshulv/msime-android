#include "learning/selection.h"

#include "msime/utf8.h"

#include <algorithm>
#include <iterator>

namespace msime {
namespace learning {

namespace {

constexpr int32_t kAddedWordWeight = 10;

struct SourceAbility {
    const char *source;
    bool learns;
    bool pins;
    bool deletes;
};

constexpr SourceAbility kSources[] = {
    {source::kQuanpin, true, true, true},
    {source::kJianpin, true, true, true},
    {source::kFuzzy, true, true, true},
    {source::kPrefix, true, true, true},
    {source::kUser, true, true, true},
    {source::kNineKey, true, true, true},
    {source::kWubi, true, true, true},
    {source::kEnglish, false, true, true},
    {source::kCompletion, true, false, true},
    {source::kCorrection, true, true, true},
    {source::kSentence, true, false, false},
    {source::kRaw, false, false, false},
    {source::kSymbol, false, false, false},
    {source::kEmoji, false, false, false},
    {source::kKaomoji, false, false, false},
    {source::kDateTime, false, false, false},
    {source::kQuickPhrase, false, false, false},
    {source::kVMode, false, false, false},
    {source::kConversion, false, false, false},
    {source::kRadical, false, false, false},
    {source::kSuperJianpin, false, false, false},
    {source::kEnglishCorrection, false, false, false},
    {source::kJapanese, false, false, false},
    {source::kLatin, false, false, false},
    {"datemenu", false, false, false},
};

const SourceAbility *ability_of(const std::string &source) {
    const auto found = std::find_if(std::begin(kSources), std::end(kSources),
                                    [&](const SourceAbility &item) { return source == item.source; });
    return found == std::end(kSources) ? nullptr : found;
}

std::string key_of(const Candidate &candidate, const std::string &raw) {
    return candidate.key.empty() ? raw : candidate.key;
}

std::string han_at_edge(const std::string &text, HanEdge edge) {
    std::u32string characters = utf8_to_utf32(text);
    if (edge == HanEdge::Last) std::reverse(characters.begin(), characters.end());
    const auto found = std::find_if(characters.begin(), characters.end(), [](char32_t cp) { return is_han(cp); });
    return found == characters.end() ? std::string() : utf32_to_utf8(std::u32string(1, *found));
}

const std::string &spelling(const Candidate &candidate) {
    return candidate.word.empty() ? candidate.text : candidate.word;
}

} // namespace

Candidate picked_candidate(const std::vector<Candidate> &candidates, size_t index, std::optional<HanEdge> edge) {
    if (index >= candidates.size()) return {};
    Candidate picked = candidates[index];
    if (edge) picked.text = han_at_edge(picked.text, *edge);
    return picked;
}

std::string stored_text(const std::vector<Candidate> &candidates, const std::string &text) {
    const auto found = std::find_if(candidates.begin(), candidates.end(),
                                    [&](const Candidate &candidate) { return candidate.text == text; });
    return found == candidates.end() ? text : spelling(*found);
}

bool is_builtin_source(const std::string &source) {
    return ability_of(source) != nullptr;
}

void record_selection(UserDictionary &user, const Candidate &candidate, const std::string &raw) {
    const SourceAbility *ability = ability_of(candidate.source);
    if (!ability || !ability->learns) return;
    if (user.add(key_of(candidate, raw), candidate.text, 1)) user.save();
}

bool pin_listed(UserDictionary &user, const std::vector<Candidate> &candidates, const std::string &text,
                const std::string &raw) {
    for (const auto &candidate : candidates) {
        if (candidate.text != text || candidate.source == source::kConversion) continue;
        const SourceAbility *ability = ability_of(candidate.source);
        if (!ability || !ability->pins || !user.pin(key_of(candidate, raw), spelling(candidate))) return false;
        user.save();
        return true;
    }
    return false;
}

bool may_delete(const std::vector<Candidate> &candidates, const std::string &text) {
    for (const auto &candidate : candidates) {
        if (candidate.text != text || candidate.source == source::kConversion) continue;
        const SourceAbility *ability = ability_of(candidate.source);
        return ability && (ability->deletes || candidate.is_user);
    }
    return true;
}

bool remove_word(UserDictionary &user, const std::string &text) {
    if (!user.remove_by_value(text)) return false;
    user.save();
    return true;
}

bool add_word(UserDictionary &user, const std::string &key, const std::string &text) {
    if (!user.add(key, text, kAddedWordWeight)) return false;
    user.save();
    return true;
}

} // namespace learning
} // namespace msime
