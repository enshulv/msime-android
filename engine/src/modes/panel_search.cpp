#include "modes/panel_search.h"

#include "modes/typed_spellings.h"
#include "msime/resources/local_tables.h"
#include "msime/utf8.h"
#include "resources/loaded_tables.h"
#include "resources/panel_names.h"

#include <algorithm>
#include <unordered_set>

namespace msime {

namespace {

constexpr size_t kFewEnoughForKin = 6;

enum Closeness {
    kNoMatch = 0,
    kEnglishWord = 40,
    kInitialsInside = 45,
    kInitials = 50,
    kPinyinInside = 60,
    kShapeInside = 65,
    kPinyin = 70,
    kShapeStart = 78,
    kNamePart = 80,
    kSame = 90,
    kSameShape = 100,
};

bool contains(const std::string &text, const std::string &part) {
    return !part.empty() && text.find(part) != std::string::npos;
}

bool is_drawn(const std::string &text) {
    return std::any_of(text.begin(), text.end(), [](char ch) { return static_cast<unsigned char>(ch) > 0x7F; });
}

int shape_match(const PanelName &entry, const std::string &typed) {
    if (entry.shape.empty()) return kNoMatch;
    if (entry.shape == typed) return kSameShape;
    if (typed.size() == 1 && (is_ascii_letter(typed.front()) || is_ascii_digit(typed.front()))) return kNoMatch;
    const size_t at = entry.shape.find(typed);
    if (at == std::string::npos) return kNoMatch;
    return at == 0 ? kShapeStart : kShapeInside;
}

int spelling_match(const PanelName &entry, const std::string &code) {
    for (size_t from = 0; from < entry.syllables.size(); ++from) {
        std::string spelled;
        std::string initials;
        for (size_t i = from; i < entry.syllables.size(); ++i) {
            spelled += entry.syllables[i];
            initials += entry.syllables[i].substr(0, 1);
        }
        if (starts_with(spelled, code)) return from == 0 ? kPinyin : kPinyinInside;
        if (code.size() > 1 && starts_with(initials, code)) return from == 0 ? kInitials : kInitialsInside;
    }
    const bool english = std::any_of(entry.words.begin(), entry.words.end(),
                                     [&](const std::string &word) { return starts_with(word, code); });
    return english ? kEnglishWord : kNoMatch;
}

int closeness(const PanelName &entry, const std::string &typed, const std::vector<std::string> &spellings) {
    int best = shape_match(entry, typed);
    if (entry.text == typed || entry.name == typed || entry.kin == typed) best = std::max<int>(best, kSame);
    if (contains(entry.name, typed)) best = std::max<int>(best, kNamePart);
    for (const auto &code : spellings) best = std::max(best, spelling_match(entry, code));
    return best;
}

std::vector<const PanelName *> named_like(char group, const std::string &typed,
                                          const std::vector<std::string> &spellings) {
    std::vector<std::pair<int, const PanelName *>> close;
    for (const auto &entry : panel_names()) {
        const int match = entry.group == group ? closeness(entry, typed, spellings) : kNoMatch;
        if (match != kNoMatch) close.emplace_back(match, &entry);
    }
    std::stable_sort(close.begin(), close.end(), [](const auto &a, const auto &b) { return a.first > b.first; });
    std::vector<const PanelName *> out;
    for (const auto &[match, entry] : close) out.push_back(entry);
    return out;
}

std::vector<std::string> in_tables(Guide group, const std::string &typed, const TypedSpellings &spellings,
                                   size_t limit) {
    switch (group) {
    case Guide::Emoji: return emoji_by_code(spellings.all, spellings.preferred, limit);
    case Guide::Kaomoji: return kaomoji_by_code(spellings.all, spellings.preferred, limit);
    case Guide::Symbol: {
        for (const auto &listed : loaded_tables().symbol_groups) {
            if (listed.name == typed) return listed.symbols;
        }
        return symbols_by_code(spellings.all, limit);
    }
    default: return {};
    }
}

std::string name_of(Guide group, const std::string &text) {
    for (const auto &entry : panel_names()) {
        if (entry.group == static_cast<char>(group) && entry.text == text && !entry.name.empty()) return entry.name;
    }
    switch (group) {
    case Guide::Emoji: return emoji_name(text);
    case Guide::Kaomoji: return kaomoji_name(text);
    case Guide::Symbol: return symbol_group_of(text);
    default: return {};
    }
}

} // namespace

std::vector<PanelHit> panel_search(const SessionOptions &options, Guide group, std::string_view typed, size_t limit) {
    if (typed.empty() || (group != Guide::Emoji && group != Guide::Kaomoji && group != Guide::Symbol)) return {};
    const std::string code = to_lower_ascii(std::string(typed));
    const TypedSpellings spellings = typed_spellings(options, code);
    std::vector<PanelHit> hits;
    std::unordered_set<std::string> seen;
    const auto add = [&](const std::string &text, bool akin) {
        if (hits.size() < limit && seen.insert(text).second) hits.push_back({text, name_of(group, text), akin});
    };
    const std::string glyph(typed);
    if (is_drawn(glyph) && !name_of(group, glyph).empty()) add(glyph, false);
    const auto named = named_like(static_cast<char>(group), code, spellings.all);
    for (const PanelName *entry : named) add(entry->text, false);
    for (const auto &text : in_tables(group, code, spellings, limit)) add(text, false);
    if (named.empty() || named.front()->kin.empty() || hits.size() >= kFewEnoughForKin) return hits;
    for (const auto &entry : panel_names()) {
        if (entry.group == static_cast<char>(group) && entry.kin == named.front()->kin) add(entry.text, true);
    }
    return hits;
}

} // namespace msime
