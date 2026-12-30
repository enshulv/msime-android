#include "pipeline/character_candidates.h"

#include "msime/lookup/autocorrect.h"
#include "msime/lookup/fuzzy.h"
#include "msime/syllables.h"
#include "msime/utf8.h"

#include <algorithm>
#include <unordered_set>

namespace msime {
namespace pipeline {

namespace {

bool names_one_syllable(const std::string &typed) {
    if (!is_complete_syllable(typed)) return false;
    return typed.size() > 1 || typed == "a" || typed == "o" || typed == "e";
}

std::vector<std::string> syllables_meant_by(const std::string &typed) {
    if (names_one_syllable(typed)) return {typed};
    std::vector<std::string> meant;
    for (const auto &syllable : intact_syllables()) {
        if (syllable.compare(0, typed.size(), typed) == 0) meant.push_back(syllable);
    }
    return meant;
}

int keys_spelling(const std::string &keys, size_t letters) {
    size_t at = 0;
    for (size_t seen = 0; at < keys.size() && seen < letters; ++at) {
        if (keys[at] != '\'') ++seen;
    }
    while (at < keys.size() && keys[at] == '\'') ++at;
    return static_cast<int>(at);
}

CharacterSlot spelled_by(const std::string &typed, const std::string &keys, size_t letters) {
    CharacterSlot slot;
    if (typed.empty()) return slot;
    slot.syllables = syllables_meant_by(typed);
    slot.consumed = keys_spelling(keys, letters);
    return slot;
}

std::string letters_only(const std::string &text) {
    std::string out = to_lower_ascii(text);
    out.erase(std::remove_if(out.begin(), out.end(), [](char ch) { return ch == '\'' || ch == ' '; }), out.end());
    return out;
}

bool keys_swapped_at(const std::string &spelled, const std::string &typed, size_t at) {
    return at + 1 < spelled.size() && spelled[at] == typed[at + 1] && spelled[at + 1] == typed[at];
}

bool spelled_key_for_key(const std::string &line, const std::string &keys) {
    const std::string spelled = letters_only(line);
    const std::string typed = letters_only(keys);
    if (spelled.size() != typed.size()) return false;
    for (size_t at = 0; at < spelled.size(); ++at) {
        if (spelled[at] == typed[at]) continue;
        if (keys_swapped_at(spelled, typed, at) || !adjacent_keys(spelled[at], typed[at])) return false;
    }
    return true;
}

std::string first_piece(const std::string &line) {
    return line.substr(0, line.find_first_of(" '"));
}

CharacterSlot first_of_grid(const Query &query, const std::string &line) {
    const auto &locks = query.composition.grid.locks;
    const std::string piece = !locks.empty() && locks.front().start == 0 ? locks.front().syllable : first_piece(line);
    return spelled_by(piece, query.composition.keys, piece.size());
}

CharacterSlot first_of_pairs(const Reading &reading, const std::string &keys) {
    std::vector<std::string> typed;
    size_t width = 0;
    for (const auto &alternative : reading.syllables) {
        if (alternative.empty()) continue;
        typed.push_back(alternative.front());
        width = static_cast<size_t>(reading.keys_per_syllable);
    }
    if (typed.empty() && !reading.spelled.empty()) {
        typed = reading.zero_initials;
        typed.push_back(reading.spelled.front().spelling);
        width = static_cast<size_t>(reading.spelled.front().keys);
    }
    if (typed.empty() && !reading.partial.empty()) {
        typed.push_back(reading.partial_spelling.empty() ? reading.partial : reading.partial_spelling);
        width = reading.partial.size();
    }
    CharacterSlot slot;
    for (const auto &piece : typed) {
        for (auto &syllable : syllables_meant_by(piece)) slot.syllables.push_back(std::move(syllable));
    }
    slot.consumed = keys_spelling(keys, width);
    return slot;
}

} // namespace

CharacterSlot character_slot(const LocalCandidates &local, const Query &query, const Scheme &scheme,
                             const std::string &spelled_line) {
    const CompositionView &composition = query.composition;
    if (query.options.mode != InputMode::Chinese || local.taken_by_mode || scheme.exclusive(query.options) ||
        local.helpcode.active() || composition.grid.helpcode.open || !composition.listing.empty() ||
        composition.keys.empty())
        return {};
    if (query.traits.grid_keys) {
        if (letters_only(spelled_line).size() != letters_only(composition.keys).size()) return {};
        return first_of_grid(query, spelled_line);
    }
    const Reading reading = scheme.read(query, local.pinyin);
    if (reading.kind == Reading::Kind::Pinyin) {
        if (!spelled_key_for_key(spelled_line, composition.keys)) return {};
        const std::string piece = first_piece(spelled_line);
        return spelled_by(piece, composition.keys, piece.size());
    }
    if (reading.kind == Reading::Kind::Syllables) return first_of_pairs(reading, composition.keys);
    return {};
}

std::vector<Candidate> character_candidates(const CharacterSlot &slot, const Query &query,
                                            const Dictionary &dictionary) {
    struct Found {
        const WordItem *item;
        std::string key;
        bool fuzzy;
        double weight;
    };
    std::vector<Found> found;
    std::unordered_set<std::string> read;
    const auto add = [&](const std::string &syllable, bool fuzzy) {
        const std::string key = canonical_umlaut(syllable);
        if (!read.insert(key).second) return;
        for (const WordItem *item : dictionary.lookup(key)) {
            if (utf8_char_count(item->value) != 1) continue;
            found.push_back({item, key, fuzzy, item->score_weight() * (fuzzy ? kFuzzyWeightRatio : 1.0)});
        }
    };
    for (const auto &syllable : slot.syllables) add(syllable, false);
    for (const auto &syllable : slot.syllables) {
        for (const auto &variant : fuzzy_syllables(syllable, query.options.fuzzy_rules)) add(variant, true);
    }
    std::stable_sort(found.begin(), found.end(), [](const Found &a, const Found &b) { return a.weight > b.weight; });

    const bool several = read.size() > 1;
    std::unordered_set<std::string> listed;
    std::vector<Candidate> out;
    for (const Found &entry : found) {
        if (!listed.insert(entry.item->value).second) continue;
        Candidate candidate;
        candidate.text = entry.item->value;
        candidate.key = entry.key;
        candidate.source = entry.fuzzy ? Source::Fuzzy : Source::Quanpin;
        if (several) candidate.annotation = entry.key;
        candidate.consumed_raw = slot.consumed;
        candidate.whole = slot.consumed == static_cast<int>(query.composition.keys.size());
        candidate.weight = entry.item->total_weight();
        candidate.added = entry.item->added;
        out.push_back(std::move(candidate));
    }
    return out;
}

} // namespace pipeline
} // namespace msime
