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

constexpr size_t kBoundarySwapped = static_cast<size_t>(-1);

std::string letters_only(const std::string &text) {
    std::string out = to_lower_ascii(text);
    out.erase(std::remove_if(out.begin(), out.end(), [](char ch) { return ch == '\'' || ch == ' '; }), out.end());
    return out;
}

std::string plain_umlaut(std::string line) {
    for (size_t at = line.find("ü"); at != std::string::npos; at = line.find("ü", at)) {
        line.replace(at, std::string("ü").size(), "v");
    }
    return line;
}

std::vector<size_t> typed_through(const std::string &spelled, const std::string &typed) {
    const size_t rows = spelled.size() + 1;
    const size_t columns = typed.size() + 1;
    const auto swapped = [&](size_t i, size_t j) {
        return i > 1 && j > 1 && spelled[i - 1] == typed[j - 2] && spelled[i - 2] == typed[j - 1] &&
               spelled[i - 1] != spelled[i - 2];
    };
    const auto substitution = [&](size_t i, size_t j) {
        if (spelled[i - 1] == typed[j - 1]) return 0;
        return adjacent_keys(spelled[i - 1], typed[j - 1]) ? 2 : 4;
    };
    std::vector<int> cost(rows * columns, 0);
    const auto at = [&](size_t i, size_t j) -> int & { return cost[i * columns + j]; };
    for (size_t i = 0; i < rows; ++i) {
        for (size_t j = 0; j < columns; ++j) {
            if (i == 0 || j == 0) {
                at(i, j) = static_cast<int>(i + j) * 2;
                continue;
            }
            int best = std::min({at(i - 1, j - 1) + substitution(i, j), at(i - 1, j) + 2, at(i, j - 1) + 2});
            if (swapped(i, j)) best = std::min(best, at(i - 2, j - 2) + 2);
            at(i, j) = best;
        }
    }
    std::vector<size_t> through(rows, kBoundarySwapped);
    size_t i = spelled.size();
    size_t j = typed.size();
    through[i] = j;
    while (i > 0) {
        if (swapped(i, j) && at(i, j) == at(i - 2, j - 2) + 2) {
            i -= 2;
            j -= 2;
        } else if (j > 0 && at(i, j) == at(i - 1, j - 1) + substitution(i, j)) {
            --i;
            --j;
        } else if (j > 0 && at(i, j) == at(i, j - 1) + 2) {
            --j;
            continue;
        } else {
            --i;
        }
        through[i] = j;
    }
    return through;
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
        const std::string line = plain_umlaut(spelled_line);
        const std::string piece = first_piece(line);
        const std::vector<size_t> through = typed_through(letters_only(line), letters_only(composition.keys));
        const size_t typed = through[letters_only(piece).size()];
        if (typed == kBoundarySwapped) return {};
        return spelled_by(piece, composition.keys, typed);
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

void append_characters(std::vector<Candidate> &shown, const CharacterSlot &slot, const Query &query,
                       const Dictionary &dictionary) {
    std::unordered_set<std::string> listed;
    for (const Candidate &candidate : shown) listed.insert(candidate.text);
    for (Candidate &character : character_candidates(slot, query, dictionary)) {
        if (listed.count(character.text) == 0) shown.push_back(std::move(character));
    }
}

} // namespace pipeline
} // namespace msime
