#include "pipeline/grid_candidates.h"

#include "arrangement/arrangement.h"
#include "arrangement/grid.h"
#include "learning/mix_memory.h"
#include "msime/date_formats.h"
#include "msime/resources/grid.h"
#include "msime/resources/local_tables.h"
#include "providers/providers.h"

#include <algorithm>

namespace msime {
namespace pipeline {

namespace {

constexpr size_t kReadingsAsked = 8;
constexpr size_t kPicturesShown = 3;

std::vector<std::string> likely_readings(const std::vector<Candidate> &candidates, const std::string &codes,
                                         KeyGrid grid) {
    std::vector<std::string> readings;
    for (const auto &candidate : candidates) {
        if (readings.size() >= kReadingsAsked) break;
        std::string letters = candidate.key;
        letters.erase(std::remove(letters.begin(), letters.end(), '\''), letters.end());
        const bool fits = grid_encode(grid, letters) == codes;
        if (fits && std::find(readings.begin(), readings.end(), letters) == readings.end()) {
            readings.push_back(letters);
        }
    }
    return readings;
}

template <class Provider>
std::vector<Offer> offers_for(const Query &query, const std::vector<std::string> &readings, Provider provider,
                              size_t limit = kPicturesShown) {
    std::vector<Offer> found;
    for (const auto &reading : readings) {
        for (const auto &offer : provider(query, providers::Spelling{reading, reading})) {
            const bool listed =
                std::any_of(found.begin(), found.end(), [&](const Offer &other) { return other.text == offer.text; });
            if (!listed && found.size() < limit) found.push_back(offer);
        }
    }
    return found;
}

std::vector<Offer> grid_offers(Blend blend, const Query &query, const std::vector<std::string> &readings) {
    switch (blend) {
    case Blend::Emoji: return offers_for(query, readings, providers::emoji, 1);
    case Blend::Kaomoji: return offers_for(query, readings, providers::kaomoji);
    case Blend::Symbol: return offers_for(query, readings, providers::symbol);
    case Blend::None:
    case Blend::Literal:
    case Blend::Phrase:
    case Blend::Latin:
    case Blend::Date:
    case Blend::DateMenu:
    case Blend::English: return {};
    }
    return {};
}

std::vector<arrangement::GridDates> grid_dates(const Query &query, const std::string &codes) {
    std::vector<arrangement::GridDates> dates;
    for (const DateWord &date : date_words()) {
        if (grid_encode(query.options.grid, date.typed) != codes) continue;
        std::vector<Offer> offers = providers::date_time(query, providers::Spelling{date.typed, date.typed});
        if (!offers.empty()) dates.push_back({date.word, std::move(offers), query.options.date_time_menu});
    }
    return dates;
}

arrangement::GridMixed gather_grid_mixed(const Query &query, const GridReading &reading,
                                         const std::vector<Candidate> &candidates) {
    arrangement::GridMixed mixed;
    const bool narrowed = reading.initial || reading.single_only || !reading.helpcode.empty();
    const size_t keys = reading.codes.size();
    if (narrowed || !query.options.mixed_candidates || keys == 0) return mixed;
    mixed.dates = grid_dates(query, reading.codes);
    if (query.resources.user && query.options.frequency_mode != FrequencyMode::Disabled &&
        query.options.quick_phrase_frequency) {
        mixed.phrase_step = learning::phrase_step_of(*query.resources.user, query.composition.keys);
    }
    const std::vector<std::string> readings =
        keys < 2 ? std::vector<std::string>{} : likely_readings(candidates, reading.codes, query.options.grid);
    for (const Blend blend : kBlends) {
        mixed.offers[static_cast<size_t>(blend)] = grid_offers(blend, query, readings);
    }
    providers::GridPhrases phrases = providers::grid_quick_phrase(query, reading.codes, arrangement::kListLimit);
    mixed.offers[static_cast<size_t>(Blend::Phrase)] = std::move(phrases.whole);
    mixed.phrase_completions = std::move(phrases.completions);
    return mixed;
}

void complete_first(const Query &query, const Reading &reading, const Lookup &lookup, std::vector<Candidate> &words) {
    const size_t listed = words.size();
    const Candidate *first = listed > 0 && words.front().whole ? &words.front() : nullptr;
    lookup.complete(query, reading, first, words);
    if (words.size() > listed && !is_sensitive_word(words.back().text)) {
        std::rotate(words.begin() + 1, words.end() - 1, words.end());
    }
}

std::string learning_slot(const CompositionView &composition) {
    std::string slot = composition.keys;
    char mark = '|';
    for (const auto &lock : composition.grid.locks) {
        slot += mark;
        slot += lock.syllable;
        mark = '\'';
    }
    return slot;
}

} // namespace

void find_grid(const Query &query, const Scheme &scheme, const Reading &reading, Lookup &lookup, T9Index &t9,
               LocalCandidates &local) {
    const Lookup::Segment segment = [&](const std::string &codes, const std::string &precise) {
        return scheme.segment(query, codes, precise);
    };
    Lookup::GridFound found = lookup.find_grid(query, reading.grid, segment);
    std::vector<GridRow> &rows = found.rows;
    local.sentences = std::move(found.sentences);
    const arrangement::GridEnglish english{providers::t9_english(query, t9, rows.empty()),
                                           providers::common_english_weight(query, t9)};
    std::vector<Candidate> words = arrangement::arrange_grid(std::move(rows), english, query, reading.grid);
    arrangement::apply_learned(words, query.resources.user);
    const GridReading &grid = reading.grid;
    if (grid.locked.empty() && !grid.initial && !grid.single_only && grid.helpcode.empty()) {
        complete_first(query, reading, lookup, words);
    }
    const arrangement::GridMixed mixed = gather_grid_mixed(query, reading.grid, words);
    const int consumed = static_cast<int>(query.composition.keys.size());
    local.candidates = arrangement::mix_grid(std::move(words), mixed, consumed);
    local.grid_slot = learning_slot(query.composition);
    if (query.resources.user && reading.grid.helpcode.empty()) {
        arrangement::place_remembered(local.candidates, *query.resources.user, local.grid_slot);
    }
    local.reading_line = scheme.reading_line(query, reading, local.candidates);
    local.choices = scheme.choices(query, reading, local.candidates);
}

} // namespace pipeline
} // namespace msime
