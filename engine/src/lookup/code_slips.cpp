#include "lookup/code_slips.h"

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
constexpr double kPairMargin = 2.5;
constexpr size_t kRescored = 3;

std::vector<CodeKey> keys_of(const GridTouch &touch) {
    const GridReading &reading = touch.reading;
    std::string locked;
    std::vector<size_t> bounds;
    for (const std::string &syllable : reading.locked) {
        bounds.push_back(locked.size());
        locked += syllable;
    }
    if (!reading.locked.empty()) bounds.push_back(locked.size());
    std::vector<CodeKey> keys(reading.typed_codes.size());
    for (size_t i = 0; i < keys.size(); ++i) {
        CodeKey &key = keys[i];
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

std::vector<CodeSlipReading> slipped_readings(const CodeSlipLattice &lattice, size_t keys,
                                              const std::vector<std::string> &locked) {
    std::vector<CodeSlipReading> out;
    for (int slips = 1; slips <= CodeSlipLattice::kMostSlips; ++slips) {
        for (CodeSlipReading &reading : lattice.ending_at(keys, slips)) {
            if (reading.syllables.size() >= kFewestSyllables && keeps_the_locks(reading.syllables, locked)) {
                out.push_back(std::move(reading));
            }
        }
    }
    return out;
}

struct Typed {
    std::vector<CodeSlipReading> readings;
    double weight = -std::numeric_limits<double>::infinity();
};

Typed as_typed(const CodeSlipLattice &lattice, const std::vector<CodeKey> &keys, size_t longest_tail) {
    Typed typed;
    for (size_t tail = 0; tail <= std::min(longest_tail, keys.size() - 1); ++tail) {
        if (tail > 0 && !lattice.starts_a_syllable(keys, keys.size() - tail)) continue;
        const double guess = tail > 0 ? kTypingTailGuess : 0.0;
        for (CodeSlipReading &reading : lattice.ending_at(keys.size() - tail, 0)) {
            typed.weight = std::max(typed.weight, reading.weight + guess);
            if (tail == 0) typed.readings.push_back(std::move(reading));
        }
    }
    return typed;
}

struct Mending {
    const std::vector<CodeKey> &keys;
    const std::vector<std::string> &locked;
    const std::set<Segments> &offered;
    const std::vector<LooseCut> &shown;
    size_t longest_tail = 0;
    double margin = 0;
};

std::optional<LikelySentence> likelier_than_typed(const Mending &mending, const CodeSlipLattice &lattice,
                                                  const Dictionary &dictionary, const LanguageModel *model,
                                                  SentenceClock clock) {
    auto slipped = slipped_readings(lattice, mending.keys.size(), mending.locked);
    if (slipped.empty()) return std::nullopt;
    const Typed typed = as_typed(lattice, mending.keys, mending.longest_tail);
    slipped.erase(std::remove_if(slipped.begin(), slipped.end(),
                                 [&](const CodeSlipReading &one) {
                                     return one.weight + kWorthRescoring <= typed.weight + kMargin;
                                 }),
                  slipped.end());
    if (slipped.empty()) return std::nullopt;
    std::stable_sort(slipped.begin(), slipped.end(),
                     [](const CodeSlipReading &a, const CodeSlipReading &b) { return a.weight > b.weight; });
    if (slipped.size() > kRescored) slipped.resize(kRescored);

    DecodeOptions decode;
    decode.model = model;
    decode.clock = clock;
    SentenceSearch search(dictionary, decode);
    double to_beat = -std::numeric_limits<double>::infinity();
    const auto trust = [&](const Segments &syllables) {
        if (const auto sentence = likely(syllables, dictionary, search)) to_beat = std::max(to_beat, sentence->score);
    };
    std::set<Segments> trusted = mending.offered;
    if (!typed.readings.empty()) trusted.insert(typed.readings.front().syllables);
    for (const Segments &syllables : trusted) trust(syllables);
    for (const LooseCut &cut : mending.shown) {
        if (const auto sentence = likely_reading(cut, dictionary, search)) to_beat = std::max(to_beat, sentence->score);
    }
    if (to_beat == -std::numeric_limits<double>::infinity()) return std::nullopt;

    std::optional<LikelySentence> best;
    double best_score = to_beat + mending.margin;
    for (const CodeSlipReading &one : slipped) {
        auto sentence = likely(one.syllables, dictionary, search);
        if (!sentence || sentence->score - one.cost <= best_score || carries_a_listed_word(sentence->text)) continue;
        best_score = sentence->score - one.cost;
        best = std::move(sentence);
    }
    if (search.timed_out()) return std::nullopt;
    return best;
}

Candidate corrected_sentence(const LikelySentence &sentence, size_t consumed, const SessionOptions &options) {
    Candidate candidate;
    candidate.text = sentence.text;
    candidate.key = sentence.key;
    candidate.source = Source::Sentence;
    candidate.consumed_raw = static_cast<int>(consumed);
    candidate.composed = true;
    candidate.marked = options.autocorrect_marker;
    return candidate;
}

bool may_mend(const SessionOptions &options, size_t keys) {
    return options.autocorrect_neighbor && options.sentence_enabled && options.mode == InputMode::Chinese &&
           keys >= kFewestSyllables;
}

bool any_strays(const CodeSlipLattice &lattice, const std::vector<CodeKey> &keys) {
    return std::any_of(keys.begin(), keys.end(), [&](const CodeKey &key) { return lattice.strays(key); });
}

bool takes_every_key_as_a_word(const Candidate &candidate, size_t keys) {
    return candidate.consumed_raw == static_cast<int>(keys) && candidate.source != Source::Fuzzy &&
           candidate.source.traits().piece == Piece::SpellsWord;
}

} // namespace

std::optional<GridRow> mended_grid_row(const GridTouch &touch, const std::vector<GridRow> &rows,
                                       const SessionOptions &options, const Dictionary &dictionary,
                                       const LanguageModel *model, SentenceClock clock, CodeSlipLattice &lattice) {
    const GridReading &reading = touch.reading;
    const size_t keys = reading.typed_codes.size();
    if (!may_mend(options, keys) || reading.spelled_only || !reading.helpcode.empty()) return std::nullopt;
    const std::vector<CodeKey> typed_keys = keys_of(touch);
    if (!any_strays(lattice, typed_keys)) return std::nullopt;
    if (std::any_of(rows.begin(), rows.end(), [keys](const GridRow &row) {
            return row.kind == GridRowKind::Word && row.covered == keys && row.complete && !row.fuzzy;
        })) {
        return std::nullopt;
    }
    lattice.follow(typed_keys, grid_code_book(options.grid), dictionary);
    std::set<Segments> offered;
    double top = 0;
    bool composed = false;
    for (const GridRow &row : rows) {
        if (row.kind == GridRowKind::Sentence) top = std::max(top, row.mass);
        if (row.covered != keys) continue;
        if (row.candidate.composed) {
            composed = true;
        } else {
            offered.insert(split_key(row.candidate.key));
        }
    }
    const std::vector<LooseCut> shown = composed ? whole_grid_cuts(reading, options) : std::vector<LooseCut>();
    const auto best = likelier_than_typed({typed_keys, reading.locked, offered, shown, kLongestTail, kMargin}, lattice,
                                          dictionary, model, clock);
    if (!best) return std::nullopt;
    GridRow row;
    row.candidate = corrected_sentence(*best, reading.typed_length, options);
    row.candidate.spelling = join_key(split_key(best->key), ' ');
    row.candidate.whole = true;
    row.kind = GridRowKind::Sentence;
    row.covered = keys;
    row.syllables = split_key(best->key).size();
    row.mass = top + 1.0;
    return row;
}

std::optional<Candidate> mended_pair_candidate(const PairTouch &touch, std::shared_ptr<const CodeBook> book,
                                               const SessionOptions &options, const Dictionary &dictionary,
                                               const LanguageModel *model, SentenceClock clock,
                                               CodeSlipLattice &lattice) {
    const size_t keys = touch.keys.size();
    if (!book || !may_mend(options, keys / book->width) || keys % book->width != 0 || touch.landings.size() != keys ||
        touch.keys.find_first_not_of(book->keys) != std::string::npos) {
        return std::nullopt;
    }
    std::vector<CodeKey> typed_keys(keys);
    for (size_t i = 0; i < keys; ++i) {
        typed_keys[i].code = touch.keys[i];
        typed_keys[i].landing = touch.landings[i];
    }
    if (!any_strays(lattice, typed_keys)) return std::nullopt;
    if (std::any_of(touch.found.begin(), touch.found.end(),
                    [keys](const Candidate &candidate) { return takes_every_key_as_a_word(candidate, keys); })) {
        return std::nullopt;
    }
    lattice.follow(typed_keys, std::move(book), dictionary);
    std::set<Segments> offered;
    for (const Candidate &candidate : touch.found) {
        if (candidate.source == Source::Sentence && !candidate.composed &&
            candidate.consumed_raw == static_cast<int>(keys)) {
            offered.insert(split_key(candidate.key));
        }
    }
    std::vector<LooseCut> shown;
    if (!touch.spelled.empty()) {
        LooseCut cut;
        size_t end = 0;
        for (const SpelledKeys &piece : touch.spelled) {
            end += static_cast<size_t>(piece.keys);
            cut.push_back(
                {piece.spelling, piece.keys == 1 ? LoosePiece::Kind::Initial : LoosePiece::Kind::Syllable, end});
        }
        shown.push_back(std::move(cut));
    }
    const auto best =
        likelier_than_typed({typed_keys, {}, offered, shown, 0, kPairMargin}, lattice, dictionary, model, clock);
    if (!best) return std::nullopt;
    return corrected_sentence(*best, keys, options);
}

} // namespace msime
