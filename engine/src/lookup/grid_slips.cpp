#include "lookup/grid_slips.h"

#include "lookup/unfinished.h"
#include "msime/lookup/nine_key.h"
#include "msime/lookup/sentence.h"
#include "msime/resources/local_tables.h"
#include "msime/utf8.h"

#include <algorithm>
#include <limits>
#include <set>

namespace msime {

namespace {

constexpr size_t kLongestTail = 5;
constexpr size_t kLongestListed = 8;
constexpr size_t kFewestSyllables = 2;
constexpr double kTypingTailGuess = -6.0;
constexpr double kWorthRescoring = 0.75;
constexpr double kMargin = 0.75;
constexpr size_t kRescored = 3;

std::vector<GridKey> keys_of(const GridTouch &touch) {
    const GridReading &reading = touch.reading;
    std::string locked;
    std::vector<size_t> bounds;
    for (const std::string &syllable : reading.locked) {
        bounds.push_back(locked.size());
        locked += syllable;
    }
    if (!reading.locked.empty()) bounds.push_back(locked.size());
    std::vector<GridKey> keys(reading.typed_codes.size());
    for (size_t i = 0; i < keys.size(); ++i) {
        GridKey &key = keys[i];
        key.code = reading.typed_codes[i];
        key.precise = reading.typed_precise[i];
        if (i < locked.size()) key.only = locked[i];
        if (i == locked.size()) key.only = reading.initial;
        key.cut_before = std::find(reading.cuts.begin(), reading.cuts.end(), i) != reading.cuts.end() ||
                         std::find(bounds.begin(), bounds.end(), i) != bounds.end();
        if (i < touch.landings.size()) key.landing = touch.landings[i];
    }
    return keys;
}

bool keeps_the_locks(const Segments &syllables, const std::vector<std::string> &locked) {
    if (syllables.size() < locked.size()) return false;
    for (size_t i = 0; i < locked.size(); ++i) {
        if (syllables[i] != canonical_umlaut(locked[i])) return false;
    }
    return true;
}

bool carries_a_listed_word(const std::string &text) {
    const std::u32string chars = utf8_to_utf32(text);
    for (size_t start = 0; start < chars.size(); ++start) {
        for (size_t size = 1; size <= std::min(kLongestListed, chars.size() - start); ++size) {
            if (is_sensitive_word(utf32_to_utf8(chars.substr(start, size)))) return true;
        }
    }
    return false;
}

std::optional<LikelySentence> likely(const Segments &syllables, const Dictionary &dictionary, SentenceSearch &search) {
    LooseCut cut;
    size_t end = 0;
    for (const std::string &syllable : syllables) {
        end += syllable.size();
        cut.push_back({syllable, LoosePiece::Kind::Syllable, end});
    }
    return likely_reading(cut, dictionary, search);
}

std::vector<GridSlipReading> slipped_readings(const GridSlipLattice &lattice, size_t keys,
                                              const std::vector<std::string> &locked) {
    std::vector<GridSlipReading> out;
    for (int slips = 1; slips <= GridSlipLattice::kMostSlips; ++slips) {
        for (GridSlipReading &reading : lattice.ending_at(keys, slips)) {
            if (reading.syllables.size() >= kFewestSyllables && keeps_the_locks(reading.syllables, locked)) {
                out.push_back(std::move(reading));
            }
        }
    }
    return out;
}

struct Typed {
    std::vector<GridSlipReading> readings;
    double weight = -std::numeric_limits<double>::infinity();
};

Typed as_typed(const GridSlipLattice &lattice, const std::vector<GridKey> &keys) {
    Typed typed;
    for (size_t tail = 0; tail <= std::min(kLongestTail, keys.size() - 1); ++tail) {
        if (tail > 0 && !lattice.starts_a_syllable(keys, keys.size() - tail)) continue;
        const double guess = tail > 0 ? kTypingTailGuess : 0.0;
        for (GridSlipReading &reading : lattice.ending_at(keys.size() - tail, 0)) {
            typed.weight = std::max(typed.weight, reading.weight + guess);
            if (tail == 0) typed.readings.push_back(std::move(reading));
        }
    }
    return typed;
}

} // namespace

std::optional<GridRow> mended_grid_row(const GridTouch &touch, const std::vector<GridRow> &rows,
                                       const SessionOptions &options, const Dictionary &dictionary,
                                       const LanguageModel *model, SentenceClock clock, GridSlipLattice &lattice) {
    const GridReading &reading = touch.reading;
    const size_t keys = reading.typed_codes.size();
    if (!options.autocorrect_neighbor || !options.sentence_enabled || options.mode != InputMode::Chinese ||
        reading.spelled_only || !reading.helpcode.empty() || keys < kFewestSyllables) {
        return std::nullopt;
    }
    const std::vector<GridKey> typed_keys = keys_of(touch);
    if (std::none_of(typed_keys.begin(), typed_keys.end(), [&](const GridKey &key) { return lattice.strays(key); })) {
        return std::nullopt;
    }
    if (std::any_of(rows.begin(), rows.end(), [keys](const GridRow &row) {
            return row.kind == GridRowKind::Word && row.covered == keys && row.complete && !row.fuzzy;
        })) {
        return std::nullopt;
    }
    lattice.follow(typed_keys, options.grid, dictionary);
    auto slipped = slipped_readings(lattice, keys, reading.locked);
    if (slipped.empty()) return std::nullopt;
    const Typed typed = as_typed(lattice, typed_keys);
    slipped.erase(std::remove_if(slipped.begin(), slipped.end(),
                                 [&](const GridSlipReading &one) {
                                     return one.weight + kWorthRescoring <= typed.weight + kMargin;
                                 }),
                  slipped.end());
    if (slipped.empty()) return std::nullopt;
    std::stable_sort(slipped.begin(), slipped.end(),
                     [](const GridSlipReading &a, const GridSlipReading &b) { return a.weight > b.weight; });
    if (slipped.size() > kRescored) slipped.resize(kRescored);

    DecodeOptions decode;
    decode.model = model;
    decode.clock = clock;
    SentenceSearch search(dictionary, decode);
    double to_beat = -std::numeric_limits<double>::infinity();
    const auto trust = [&](const Segments &syllables) {
        if (const auto sentence = likely(syllables, dictionary, search)) to_beat = std::max(to_beat, sentence->score);
    };
    std::set<Segments> trusted;
    if (!typed.readings.empty()) trusted.insert(typed.readings.front().syllables);
    bool composed = false;
    for (const GridRow &row : rows) {
        if (row.covered != keys) continue;
        if (row.candidate.composed) {
            composed = true;
        } else {
            trusted.insert(split_key(row.candidate.key));
        }
    }
    for (const Segments &syllables : trusted) trust(syllables);
    if (composed) {
        for (const LooseCut &cut : whole_grid_cuts(reading, options)) {
            if (const auto sentence = likely_reading(cut, dictionary, search)) {
                to_beat = std::max(to_beat, sentence->score);
            }
        }
    }
    if (to_beat == -std::numeric_limits<double>::infinity()) return std::nullopt;

    std::optional<LikelySentence> best;
    double best_score = to_beat + kMargin;
    for (const GridSlipReading &one : slipped) {
        auto sentence = likely(one.syllables, dictionary, search);
        if (!sentence || sentence->score - one.cost <= best_score || carries_a_listed_word(sentence->text)) continue;
        best_score = sentence->score - one.cost;
        best = std::move(sentence);
    }
    if (!best || search.timed_out()) return std::nullopt;

    const Segments syllables = split_key(best->key);
    double top = 0;
    for (const GridRow &row : rows) {
        if (row.kind == GridRowKind::Sentence) top = std::max(top, row.mass);
    }
    GridRow row;
    row.candidate.text = best->text;
    row.candidate.key = best->key;
    row.candidate.source = Source::Sentence;
    row.candidate.consumed_raw = static_cast<int>(reading.typed_length);
    row.candidate.composed = true;
    row.candidate.whole = true;
    row.candidate.marked = options.autocorrect_marker;
    row.candidate.spelling = join_key(syllables, ' ');
    row.kind = GridRowKind::Sentence;
    row.covered = keys;
    row.syllables = syllables.size();
    row.mass = top + 1.0;
    return row;
}

} // namespace msime
