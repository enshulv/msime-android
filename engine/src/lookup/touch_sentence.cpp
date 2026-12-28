#include "lookup/touch_sentence.h"

#include "lookup/correction.h"
#include "lookup/slip_lattice.h"
#include "lookup/unfinished.h"
#include "msime/lookup/autocorrect.h"
#include "msime/lookup/sentence.h"
#include "msime/syllables.h"

#include <algorithm>
#include <limits>
#include <string_view>

namespace msime {

namespace {

constexpr size_t kShortest = 8;
constexpr size_t kLongest = 64;
constexpr size_t kTypedCuts = 3;
constexpr std::ptrdiff_t kAbbreviatedLetters = 2;
constexpr std::string_view kSyllableEndings[] = {"n", "g", "ng", "i", "o", "u"};
constexpr size_t kLongestSyllable = 6;
constexpr double kTypingTailGuess = -6.0;
constexpr double kWorthRescoring = 1.5;

std::optional<double> typed_guess(const std::string &input, const SlipLattice &lattice) {
    std::optional<double> best = lattice.as_typed(input.size());
    for (size_t tail = 1; tail <= std::min(kLongestSyllable, input.size()); ++tail) {
        if (!is_pinyin_prefix(std::string_view(input).substr(input.size() - tail))) continue;
        const auto before = lattice.as_typed(input.size() - tail);
        if (before) best = best ? std::max(*best, *before + kTypingTailGuess) : *before + kTypingTailGuess;
    }
    return best;
}

double bare_pieces(const LooseCut &cut) {
    return static_cast<double>(std::count_if(
        cut.begin(), cut.end(), [](const LoosePiece &piece) { return piece.kind != LoosePiece::Kind::Syllable; }));
}

std::vector<LooseCut> still_typing(const std::string &input) {
    std::vector<LooseCut> out;
    for (size_t length = 1; length <= std::min(kLongestSyllable, input.size() - 1); ++length) {
        const size_t start = input.size() - length;
        for (const std::string_view rest : kSyllableEndings) {
            std::string last = input.substr(start);
            last += rest;
            if (!is_complete_syllable(last)) continue;
            for (LooseCut cut : loose_segmentations(input.substr(0, start), kTypedCuts)) {
                cut.push_back({last, LoosePiece::Kind::Syllable, input.size()});
                out.push_back(std::move(cut));
            }
        }
    }
    return out;
}

bool starts_a_word(const LooseCut &cut, std::string_view tail, const Dictionary &dict) {
    std::string key;
    for (const LoosePiece &piece : cut) {
        if (piece.kind != LoosePiece::Kind::Syllable) return false;
        key += canonical_umlaut(piece.text);
        key += '\'';
    }
    if (tail.empty()) {
        if (key.empty()) return false;
        key.pop_back();
    }
    key += tail;
    return dict.has_prefix(key);
}

bool spells_toward_a_word(const std::string &input, const std::vector<LooseCut> &cuts, const Dictionary &dict) {
    const auto starts = [&](std::string_view tail) {
        return [&, tail](const LooseCut &cut) { return starts_a_word(cut, tail, dict); };
    };
    if (std::any_of(cuts.begin(), cuts.end(), starts({}))) return true;
    for (size_t length = 1; length <= std::min(kLongestSyllable, input.size() - 1); ++length) {
        const std::string_view tail = std::string_view(input).substr(input.size() - length);
        if (!is_pinyin_prefix(tail)) continue;
        const auto head = loose_segmentations(input.substr(0, input.size() - length), kTypedCuts);
        if (std::any_of(head.begin(), head.end(), starts(tail))) return true;
    }
    return false;
}

bool passes_over_a_whole_word(const std::string &sentence, const std::vector<Candidate> &listed,
                              const Dictionary &dict) {
    bool held_back = false;
    for (const Candidate &candidate : listed) {
        if (!candidate.whole) continue;
        const auto &words = dict.lookup(candidate.key);
        if (std::none_of(words.begin(), words.end(),
                         [&](const WordItem *word) { return word->value == candidate.text; })) {
            continue;
        }
        if (candidate.text == sentence) return false;
        held_back = true;
    }
    return held_back;
}

bool settled_by_word_correction(const std::vector<Candidate> &listed, const std::string &input) {
    return std::any_of(listed.begin(), listed.end(), [&](const Candidate &candidate) {
        if (!candidate.whole || candidate.source.kind() != Source::Correction) return false;
        std::string letters = candidate.key;
        letters.erase(std::remove(letters.begin(), letters.end(), '\''), letters.end());
        if (letters.size() != input.size()) return letters.size() > input.size();
        return std::is_permutation(letters.begin(), letters.end(), input.begin());
    });
}

bool mostly_abbreviated(const LooseCut &cut) {
    return 2 * bare_pieces(cut) > static_cast<double>(cut.size());
}

bool abbreviates_apart(const LooseCut &cut) {
    return std::adjacent_find(cut.begin(), cut.end(), [](const LoosePiece &first, const LoosePiece &second) {
               return first.kind != LoosePiece::Kind::Syllable && second.kind != LoosePiece::Kind::Syllable &&
                      first.text.back() != second.text.front() &&
                      !adjacent_keys(first.text.back(), second.text.front());
           }) != cut.end();
}

bool abbreviates_on_purpose(const LooseCut &cut) {
    const auto bare = [](const LoosePiece &piece) { return piece.kind != LoosePiece::Kind::Syllable; };
    const auto run = std::adjacent_find(cut.begin(), cut.end(), [&](const LoosePiece &first, const LoosePiece &second) {
        return bare(first) && bare(second);
    });
    return run != cut.end() && std::count_if(cut.begin(), cut.end(), bare) == kAbbreviatedLetters;
}

struct Doubt {
    double bare_cost = 0;
    double margin = 0;
    double clean_margin = 0;
    bool keeps_tail = false;
};

constexpr Doubt kAsTypedTrusted{2.5, 0.75, 5.0, true};
constexpr Doubt kTouchedNear{2.0, 0.75, 0.0, false};
constexpr Doubt kEdited{4.0, 0.0, 4.0, true};
constexpr size_t kFewestEditedSyllables = 4;
constexpr size_t kShortestTwiceEdited = 12;
constexpr double kEditLead = 1.5;
constexpr int kTouchedNearOdds = 5;
constexpr size_t kBriefSyllables = 4;
constexpr double kBriefCleanMargin = 1.5;

Doubt doubt(const SlippedReading &reading, bool by_touch) {
    if (reading.edits > 0) return kEdited;
    return by_touch && reading.evidence >= kTouchedNearOdds ? kTouchedNear : kAsTypedTrusted;
}

struct TypedReading {
    double score = 0;
    double bare = 0;
};

void read_as_typed(std::vector<TypedReading> &out, const std::vector<LooseCut> &cuts, const Dictionary &dict,
                   SentenceSearch &search) {
    for (const LooseCut &cut : cuts) {
        if (const auto sentence = likely_reading(cut, dict, search)) out.push_back({sentence->score, bare_pieces(cut)});
    }
}

double best_as_typed(const std::vector<TypedReading> &readings, double bare_cost) {
    double best = -std::numeric_limits<double>::infinity();
    for (const TypedReading &reading : readings) best = std::max(best, reading.score - bare_cost * reading.bare);
    return best;
}

struct SwappedSentence {
    LikelySentence sentence;
    const SlippedReading *reading = nullptr;
};

const SwappedSentence *clearly_ahead(const std::vector<SwappedSentence> &swapped,
                                     const std::vector<TypedReading> &typed, bool clean, bool by_touch) {
    double unedited = -std::numeric_limits<double>::infinity();
    for (const SwappedSentence &one : swapped) {
        if (one.reading->edits == 0) unedited = std::max(unedited, one.sentence.score - one.reading->cost);
    }
    const SwappedSentence *best = nullptr;
    const SwappedSentence *best_edit = nullptr;
    double ahead = 0;
    double edit_score = unedited + kEditLead;
    for (const SwappedSentence &one : swapped) {
        const Doubt held = doubt(*one.reading, by_touch);
        const bool brief = one.reading->syllables.size() <= kBriefSyllables;
        const double spelt = clean ? std::max(held.clean_margin, brief ? kBriefCleanMargin : 0.0) : 0.0;
        const double score = one.sentence.score - one.reading->cost;
        const double lead = score - best_as_typed(typed, held.bare_cost) - held.margin - spelt;
        if (one.reading->edits == 0) {
            if (lead <= ahead) continue;
            ahead = lead;
            best = &one;
        } else if (lead > 0 && score > edit_score) {
            edit_score = score;
            best_edit = &one;
        }
    }
    return best_edit ? best_edit : best;
}

} // namespace

std::optional<Candidate> neighbouring_key_sentence(const std::string &input, const std::vector<Candidate> &listed,
                                                   const Dictionary &dict, const DecodeOptions &options) {
    if (!options.correction.neighbor || !options.sentence_enabled || !options.compose || options.accepts ||
        options.exhaustive || input.size() < kShortest || input.size() > kLongest ||
        input.find('\'') != std::string::npos || (options.kept_as_typed && options.kept_as_typed->count(input))) {
        return std::nullopt;
    }
    SlipLattice own;
    SlipLattice &lattice = options.slips ? *options.slips : own;
    lattice.follow(input, options.landings, dict);
    auto readings = lattice.slipped();
    const int most_edits = input.size() < kShortestTwiceEdited ? 1 : 2;
    const std::optional<double> unedited = typed_guess(input, lattice);
    for (SlippedReading &reading : lattice.edited()) {
        if (reading.edits <= most_edits && reading.syllables.size() >= kFewestEditedSyllables &&
            (!unedited || reading.weight > *unedited + kEdited.margin)) {
            readings.push_back(std::move(reading));
        }
    }
    const bool by_touch = lattice.by_touch();
    if (readings.empty()) return std::nullopt;
    const std::optional<double> guess = typed_guess(input, lattice);
    if (guess && std::none_of(readings.begin(), readings.end(), [&](const SlippedReading &reading) {
            return reading.weight > *guess + doubt(reading, by_touch).margin - kWorthRescoring;
        })) {
        return std::nullopt;
    }

    const auto cuts = loose_segmentations(input, kTypedCuts);
    if (cuts.empty() || spells_toward_a_word(input, cuts, dict)) return std::nullopt;
    SentenceSearch search(dict, options);
    std::vector<TypedReading> typed;
    read_as_typed(typed, cuts, dict, search);
    if (typed.empty()) return std::nullopt;
    const bool clean = bare_pieces(cuts.front()) == 0;
    const bool ends_bare = !cuts.front().empty() && cuts.front().back().kind != LoosePiece::Kind::Syllable;

    const bool already_settled = abbreviates_on_purpose(cuts.front()) || settled_by_word_correction(listed, input);
    const bool spelled_out_elsewhere = mostly_abbreviated(cuts.front()) || abbreviates_apart(cuts.front()) ||
                                       settled_by_word_correction(listed, input);

    std::vector<SwappedSentence> swapped;
    for (const SlippedReading &reading : readings) {
        const Doubt held = doubt(reading, by_touch);
        const bool settled = reading.edits > 0 ? spelled_out_elsewhere : already_settled;
        if (held.keeps_tail && (settled || ((ends_bare || reading.edits > 0) && reading.tail_slipped))) continue;
        if (auto sentence = likely_reading(reading.cut, dict, search)) swapped.push_back({*sentence, &reading});
    }
    if (!clearly_ahead(swapped, typed, clean, by_touch)) return std::nullopt;
    read_as_typed(typed, still_typing(input), dict, search);
    const SwappedSentence *best = clearly_ahead(swapped, typed, clean, by_touch);
    if (!best || search.timed_out() || passes_over_a_whole_word(best->sentence.text, listed, dict)) return std::nullopt;

    CorrectedReading corrected;
    corrected.syllables = best->reading->syllables;
    corrected.offsets = best->reading->offsets;
    corrected.errors = 1;
    Candidate row = corrected_candidate(input, corrected, best->sentence.text, best->sentence.key, options);
    if (best->reading->edits > 0) row.spelling = join_key(best->reading->syllables, ' ');
    return row;
}

} // namespace msime
