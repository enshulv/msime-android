#include "lookup/lookup.h"

#include "lookup/code_slips.h"
#include "lookup/completion.h"
#include "msime/lookup/lattice.h"
#include "msime/lookup/retention.h"
#include "msime/lookup/sentence.h"
#include "msime/lookup/wubi.h"
#include "msime/lookup/zhuyin.h"
#include "msime/resources/grid.h"
#include "msime/resources/word_of.h"
#include "msime/syllables.h"
#include "msime/utf8.h"

#include <algorithm>

namespace msime {

namespace {

constexpr size_t kMaxCandidates = 96;

DecodeOptions decode_options(const Query &query) {
    const SessionOptions &options = query.options;
    DecodeOptions out;
    out.clock = query.resources.sentence_clock;
    out.fuzzy_rules = options.fuzzy_rules;
    out.jianpin_enabled = options.jianpin_enabled;
    out.sentence_enabled = options.sentence_enabled;
    out.correction.transposition = options.autocorrect_transposition;
    out.correction.neighbor = options.autocorrect_neighbor;
    out.correction.deletion = options.autocorrect_deletion;
    out.correction.insertion = options.autocorrect_insertion;
    out.correction_marker = options.autocorrect_marker;
    out.sentence_show_next = options.sentence_show_next_on_duplicate;
    out.sentence_badge = options.sentence_source_badge;
    out.max_candidates = kMaxCandidates;
    return out;
}

constexpr size_t kLeadingReadings = 4;
constexpr size_t kRetainedReadings = 8;

bool spells(KeyGrid grid, const GridReading &reading, const GridPath &path) {
    std::string letters;
    for (const auto &syllable : path.syllables) letters += syllable;
    if (letters.size() != reading.codes.size()) return false;
    for (size_t i = 0; i < letters.size(); ++i) {
        const bool precise = !reading.precise[i] || reading.precise[i] == letters[i];
        if (!precise || grid_code_of(grid, letters[i]) != reading.codes[i]) return false;
    }
    return true;
}

void keep(KeyGrid grid, GridReading &reading, const std::vector<std::vector<std::string>> &previous,
          const Lookup::Segment &segment) {
    const auto rest_of = [&](const std::string &rest) {
        return segment(rest, reading.precise.substr(reading.precise.size() - rest.size()));
    };
    for (auto &path : retained_paths(previous, reading.codes, rest_of)) {
        const bool listed = std::any_of(reading.paths.begin(), reading.paths.end(), [&](const GridPath &other) {
            return other.tail_complete == path.tail_complete && other.syllables == path.syllables;
        });
        if (!listed && spells(grid, reading, path)) reading.paths.push_back(std::move(path));
    }
}

std::vector<std::vector<std::string>> leading_readings(const std::vector<GridRow> &rows, size_t keys,
                                                       const std::vector<std::vector<std::string>> &previous) {
    std::vector<const GridRow *> whole;
    for (const auto &row : rows) {
        if (row.covered == keys && !row.fuzzy && row.kind != GridRowKind::Initials) whole.push_back(&row);
    }
    std::stable_sort(whole.begin(), whole.end(), [](const GridRow *a, const GridRow *b) {
        if (a->kind != b->kind) return a->kind < b->kind;
        return a->mass > b->mass;
    });
    std::vector<std::vector<std::string>> readings;
    const auto add = [&](const std::vector<std::string> &reading, size_t limit) {
        if (readings.size() < limit && std::find(readings.begin(), readings.end(), reading) == readings.end()) {
            readings.push_back(reading);
        }
    };
    for (const auto *row : whole) add(split_key(row->candidate.key), kLeadingReadings);
    for (const auto &reading : previous) add(reading, kRetainedReadings);
    return readings;
}

std::vector<CandidateGroup> single(std::vector<Candidate> candidates, DictionaryKind kind = DictionaryKind::Pinyin) {
    std::vector<CandidateGroup> groups(1);
    groups.front().candidates = std::move(candidates);
    for (Candidate &candidate : groups.front().candidates) candidate.kind = kind;
    return groups;
}

std::vector<EnglishWord> all_words(const Dictionary &english) {
    std::vector<EnglishWord> words;
    words.reserve(english.size());
    for (char initial = 'a'; initial <= 'z'; ++initial) {
        for (auto &item : english.words_with_prefix(std::string(1, initial))) {
            words.push_back({std::move(item.value), item.weight});
        }
    }
    return words;
}

bool typed_in_full(const Reading &reading) {
    if (reading.kind == Reading::Kind::Grid) return true;
    if (reading.kind == Reading::Kind::Pinyin) return is_complete_pinyin_input(reading.input);
    return reading.kind == Reading::Kind::Syllables && reading.partial.empty() && reading.spelled.empty();
}

bool has_capitals(const Query &query) {
    const std::string &typed = query.composition.literal();
    return typed != to_lower_ascii(typed);
}

bool is_english_word(const Query &query) {
    const Dictionary *english = query.resources.english;
    return english && english->loaded() && query.options.mixed_candidates && query.options.english_enabled &&
           !english->lookup(to_lower_ascii(query.composition.keys)).empty();
}

} // namespace

std::vector<Candidate> Lookup::correct_english(const Query &query) {
    const Dictionary *english = query.resources.english;
    if (!english || !english->loaded()) return {};
    if (!corrector_ || corrected_from_ != english || corrected_size_ != english->size()) {
        corrector_ = std::make_unique<EnglishCorrector>(all_words(*english));
        corrected_from_ = english;
        corrected_size_ = english->size();
    }
    std::vector<Candidate> out;
    for (auto &word : corrector_->correct(query.composition.keys)) {
        Candidate candidate;
        candidate.text = std::move(word.text);
        candidate.key = to_lower_ascii(candidate.text);
        candidate.weight = word.weight;
        out.push_back(std::move(candidate));
    }
    return out;
}

void Lookup::complete(const Query &query, const Reading &reading, const Candidate *first,
                      std::vector<Candidate> &candidates) const {
    const Resources &resources = query.resources;
    if (!query.options.prefix_completion_enabled || !first || !resources.dictionary || !typed_in_full(reading)) return;
    const Dictionary &dictionary = pinyin_.bind(*resources.dictionary, resources.user, DictionaryKind::Pinyin);
    auto longer = complete_long_word(*first, dictionary, query.options.prefix_completion_min_chars,
                                     resources.dictionary->language_model());
    if (longer) candidates.push_back(std::move(*longer));
}

const Dictionary &Lookup::pinyin_words(const Query &query) {
    return pinyin_.bind(*query.resources.dictionary, query.resources.user, DictionaryKind::Pinyin);
}

std::vector<CandidateGroup> Lookup::find(const Query &query, const Reading &reading, const LookupFilter *filter) {
    const Resources &resources = query.resources;
    DecodeOptions options = decode_options(query);
    if (filter) {
        options.accepts = filter->accepts;
        options.exhaustive = filter->exhaustive;
    }
    const auto pinyin = [&]() -> const Dictionary & {
        return pinyin_.bind(*resources.dictionary, resources.user, DictionaryKind::Pinyin);
    };
    if (resources.dictionary) options.model = resources.dictionary->language_model();
    options.compose = !is_english_word(query) && !has_capitals(query);
    switch (reading.kind) {
    case Reading::Kind::None: break;
    case Reading::Kind::Pinyin:
        if (!resources.dictionary) break;
        {
            const auto landings = query.landings ? query.landings->under(reading.input) : std::vector<KeyLanding>{};
            options.landings = &landings;
            options.slips = &slips_;
            options.repairs = &repairs_;
            options.kept_as_typed = query.kept_as_typed;
            return single(decode_quanpin(reading.input, pinyin(), options));
        }
    case Reading::Kind::Syllables:
        if (!resources.dictionary) break;
        if (!reading.spelled.empty()) {
            return single(decode_spelled(reading.spelled, reading.zero_initials, pinyin(), options));
        }
        return single(decode_readings(reading.syllables, {reading.partial, reading.partial_spelling},
                                      reading.keys_per_syllable, pinyin(), options));
    case Reading::Kind::Grid: break;
    case Reading::Kind::Code: {
        if (!resources.wubi) break;
        const DictionaryKind kind = wubi_kind(*resources.wubi);
        const Dictionary &table = wubi_.bind(*resources.wubi, resources.user, kind);
        return single(decode_wubi(reading.input, table, reading.wildcard), kind);
    }
    case Reading::Kind::Zhuyin: break;
    }
    return {};
}

SentenceChoices Lookup::sentence_choices(const Query &query, const Reading &reading) {
    const Dictionary *dict = query.resources.dictionary;
    const UserDictionary *user = query.resources.user;
    const bool spelled = reading.kind == Reading::Kind::Pinyin || reading.kind == Reading::Kind::Syllables;
    if (!dict || !spelled) return {};
    DecodeOptions options = decode_options(query);
    options.sentence_enabled = true;
    return [this, dict, user, options, reading](size_t limit) mutable -> std::vector<RankedSentence> {
        const Dictionary &bound = pinyin_.bind(*dict, user, DictionaryKind::Pinyin);
        options.model = dict->language_model();
        options.sentence_alternatives = limit;
        SentenceSearch search(bound, options);
        options.sentences = &search;
        if (reading.kind == Reading::Kind::Pinyin) {
            decode_quanpin(reading.input, bound, options);
        } else if (!reading.spelled.empty()) {
            decode_spelled(reading.spelled, reading.zero_initials, bound, options);
        } else {
            decode_readings(reading.syllables, {reading.partial, reading.partial_spelling}, reading.keys_per_syllable,
                            bound, options);
        }
        return search.ranked(limit);
    };
}

SentenceChoices Lookup::grid_sentence_choices(const Query &query, const GridReading &reading) {
    const Dictionary *dict = query.resources.dictionary;
    const UserDictionary *user = query.resources.user;
    const bool narrowed = !reading.helpcode.empty();
    if (!dict || narrowed) return {};
    std::vector<Segments> paths;
    for (const auto &path : reading.paths) {
        if (path.tail_complete) paths.push_back(path.syllables);
    }
    DecodeOptions options = decode_options(query);
    options.sentence_enabled = true;
    return [this, dict, user, options, paths](size_t limit) mutable -> std::vector<RankedSentence> {
        const Dictionary &bound = pinyin_.bind(*dict, user, DictionaryKind::Pinyin);
        options.model = dict->language_model();
        options.sentence_alternatives = limit;
        SentenceSearch search(bound, options);
        for (const auto &path : paths) search.add(path, 0);
        return search.ranked(limit);
    };
}

std::optional<Candidate> Lookup::latin_sentence(const Query &query, const LatinPath &path) {
    const Resources &resources = query.resources;
    if (!query.options.sentence_enabled || !resources.dictionary) return std::nullopt;
    DecodeOptions options = decode_options(query);
    options.model = resources.dictionary->language_model();
    SentenceSearch search(pinyin_.bind(*resources.dictionary, resources.user, DictionaryKind::Pinyin), options);
    search.add(path.syllables, static_cast<int>(query.composition.keys.size()), path.words);
    auto found = search.settle([](const std::string &) { return false; });
    if (found.empty()) return std::nullopt;
    found.front().source = Source::Latin;
    return std::move(found.front());
}

Conversion Lookup::convert(const Query &query, const Reading &reading) const {
    const Resources &resources = query.resources;
    const Dictionary *zhuyin =
        resources.zhuyin ? &zhuyin_.bind(*resources.zhuyin, resources.user, DictionaryKind::Zhuyin) : nullptr;
    Conversion out = decode_zhuyin(reading.input, reading.zhuyin, reading.fixed, zhuyin);
    for (auto &candidate : out.candidates) candidate.kind = DictionaryKind::Zhuyin;
    return out;
}

Lookup::GridFound Lookup::find_grid(const Query &query, const GridReading &reading, const Segment &segment) {
    if (!query.resources.dictionary) return {};
    const bool free_form = reading.cuts.empty() && reading.locked.empty() && !reading.initial;
    if (retained_grid_ != query.options.grid || reading.codes.size() <= 1) retained_.clear();
    retained_grid_ = query.options.grid;
    if (!free_form || reading.codes.size() <= 1) {
        std::vector<GridRow> rows = grid_rows(
            reading, query.options,
            pinyin_.bind(*query.resources.dictionary, query.resources.user, DictionaryKind::Pinyin),
            query.resources.dictionary->language_model(), query.resources.user, query.resources.sentence_clock);
        mend_grid(query, reading, rows);
        return {std::move(rows), grid_sentence_choices(query, reading)};
    }

    Readings previous;
    for (size_t keys = 1; keys < reading.codes.size(); ++keys) previous = readings_after(query, reading, keys, segment);
    GridReading extended = reading;
    keep(query.options.grid, extended, previous, segment);
    std::vector<GridRow> rows =
        grid_rows(extended, query.options,
                  pinyin_.bind(*query.resources.dictionary, query.resources.user, DictionaryKind::Pinyin),
                  query.resources.dictionary->language_model(), query.resources.user, query.resources.sentence_clock);
    retained_[reading.codes + '/' + reading.precise] = leading_readings(rows, reading.codes.size(), previous);
    mend_grid(query, reading, rows);
    return {std::move(rows), grid_sentence_choices(query, extended)};
}

void Lookup::mend_grid(const Query &query, const GridReading &reading, std::vector<GridRow> &rows) {
    if (!query.landings) return;
    const std::string &raw = query.composition.keys;
    const std::vector<KeyLanding> under = query.landings->under(raw);
    if (under.size() != raw.size()) return;
    std::vector<KeyLanding> landings;
    for (size_t i = 0; i < raw.size(); ++i) {
        if (raw[i] != '\'') landings.push_back(under[i]);
    }
    auto mended =
        mended_grid_row({reading, landings}, rows, query.options,
                        pinyin_.bind(*query.resources.dictionary, query.resources.user, DictionaryKind::Pinyin),
                        query.resources.dictionary->language_model(), query.resources.sentence_clock, code_slips_);
    if (!mended) return;
    if (query.options.sentence_source_badge) mended->candidate.annotation = kSentenceBadge;
    rows.push_back(std::move(*mended));
}

std::optional<Candidate> Lookup::mended_pairs(const Query &query, std::shared_ptr<const CodeBook> book,
                                              const std::vector<Candidate> &found,
                                              const std::vector<SpelledKeys> &spelled) {
    const std::string &raw = query.composition.keys;
    if (!book || !query.landings || !query.resources.dictionary || is_english_word(query) || has_capitals(query)) {
        return std::nullopt;
    }
    const std::vector<KeyLanding> landings = query.landings->under(raw);
    auto mended = mended_pair_candidate(
        {raw, landings, found, spelled}, std::move(book), query.options,
        pinyin_.bind(*query.resources.dictionary, query.resources.user, DictionaryKind::Pinyin),
        query.resources.dictionary->language_model(), query.resources.sentence_clock, pair_slips_);
    if (mended && query.options.sentence_source_badge) mended->annotation = kSentenceBadge;
    return mended;
}

Lookup::Readings Lookup::readings_after(const Query &query, const GridReading &reading, size_t keys,
                                        const Segment &segment) {
    GridReading prefix;
    prefix.codes = reading.codes.substr(0, keys);
    prefix.precise = reading.precise.substr(0, keys);
    const std::string cached = prefix.codes + '/' + prefix.precise;
    const auto found = retained_.find(cached);
    if (found != retained_.end()) return found->second;

    const auto shorter = retained_.find(reading.codes.substr(0, keys - 1) + '/' + reading.precise.substr(0, keys - 1));
    const Readings previous = shorter == retained_.end() ? Readings() : shorter->second;
    prefix.consumed_raw.assign(reading.consumed_raw.begin(),
                               reading.consumed_raw.begin() + static_cast<std::ptrdiff_t>(keys + 1));
    prefix.spelled_only = reading.spelled_only;
    prefix.whole_only = true;
    prefix.paths = segment(prefix.codes, prefix.precise);
    keep(query.options.grid, prefix, previous, segment);
    SessionOptions options = query.options;
    options.jianpin_enabled = false;
    const auto rows = grid_rows(
        prefix, options, pinyin_.bind(*query.resources.dictionary, query.resources.user, DictionaryKind::Pinyin));
    Readings readings = leading_readings(rows, keys, previous);
    retained_.emplace(cached, readings);
    return readings;
}

} // namespace msime
