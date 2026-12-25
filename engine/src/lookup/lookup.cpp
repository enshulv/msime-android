#include "lookup/lookup.h"

#include "lookup/completion.h"
#include "msime/lookup/lattice.h"
#include "msime/lookup/wubi.h"
#include "msime/lookup/zhuyin.h"
#include "msime/syllables.h"
#include "msime/utf8.h"

namespace msime {

namespace {

constexpr size_t kMaxCandidates = 96;

DecodeOptions decode_options(const SessionOptions &options) {
    DecodeOptions out;
    out.fuzzy_rules = options.fuzzy_rules;
    out.jianpin_enabled = options.jianpin_enabled;
    out.sentence_enabled = options.sentence_enabled;
    out.correction.transposition = options.autocorrect_transposition;
    out.correction.neighbor = options.autocorrect_neighbor;
    out.correction.deletion = options.autocorrect_deletion;
    out.correction.insertion = options.autocorrect_insertion;
    out.correction_marker = options.autocorrect_marker;
    out.max_candidates = kMaxCandidates;
    return out;
}

std::vector<CandidateGroup> single(std::vector<Candidate> candidates) {
    std::vector<CandidateGroup> groups(1);
    groups.front().candidates = std::move(candidates);
    return groups;
}

std::vector<EnglishWord> all_words(const Dictionary &english) {
    std::vector<EnglishWord> words;
    words.reserve(english.size());
    for (char initial = 'a'; initial <= 'z'; ++initial) {
        for (const auto *item : english.lookup_raw_prefix(std::string(1, initial), english.size())) {
            words.push_back({item->value, item->weight});
        }
    }
    return words;
}

bool typed_in_full(const Reading &reading) {
    if (reading.kind == Reading::Kind::Grid) return true;
    if (reading.kind == Reading::Kind::Pinyin) return is_complete_pinyin_input(reading.input);
    return reading.kind == Reading::Kind::Syllables && reading.partial.empty();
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
    auto longer =
        complete_long_word(*first, *resources.dictionary, resources.user, query.options.prefix_completion_min_chars);
    if (longer) candidates.push_back(std::move(*longer));
}

std::vector<CandidateGroup> Lookup::find(const Query &query, const Reading &reading) {
    const Resources &resources = query.resources;
    const DecodeOptions options = decode_options(query.options);
    if (reading.kind == Reading::Kind::Grid && (!nine_key_ || nine_key_->grid() != query.options.grid)) {
        nine_key_ = std::make_unique<NineKeyDecoder>(query.options.grid);
    }
    switch (reading.kind) {
    case Reading::Kind::None: break;
    case Reading::Kind::Pinyin:
        if (!resources.dictionary) break;
        return single(decode_quanpin(reading.input, *resources.dictionary, *resources.user, options));
    case Reading::Kind::Syllables:
        if (!resources.dictionary) break;
        return single(decode_readings(reading.syllables, reading.partial, reading.keys_per_syllable,
                                      *resources.dictionary, *resources.user, options));
    case Reading::Kind::Grid:
        if (!resources.dictionary) break;
        return nine_key_->decode_unranked(reading.input, *resources.dictionary, *resources.user, options);
    case Reading::Kind::Code:
        if (!resources.wubi) break;
        return single(decode_wubi(reading.input, *resources.wubi, reading.wildcard));
    case Reading::Kind::Zhuyin: break;
    }
    return {};
}

Conversion Lookup::convert(const Query &query, const Reading &reading) const {
    const Resources &resources = query.resources;
    return decode_zhuyin(reading.input, reading.zhuyin, reading.fixed, resources.zhuyin, *resources.user);
}

} // namespace msime
