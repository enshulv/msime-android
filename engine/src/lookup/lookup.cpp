#include "lookup/lookup.h"

#include "msime/lookup/lattice.h"
#include "msime/lookup/wubi.h"
#include "msime/lookup/zhuyin.h"

namespace msime {

namespace {

constexpr size_t kMaxCandidates = 96;

DecodeOptions decode_options(const SessionOptions &options) {
    DecodeOptions out;
    out.fuzzy_rules = options.fuzzy_rules;
    out.jianpin_enabled = options.jianpin_enabled;
    out.sentence_enabled = options.sentence_enabled;
    out.prefix_completion_enabled = options.prefix_completion_enabled;
    out.max_candidates = kMaxCandidates;
    return out;
}

std::vector<CandidateGroup> single(std::vector<Candidate> candidates) {
    std::vector<CandidateGroup> groups(1);
    groups.front().candidates = std::move(candidates);
    return groups;
}

} // namespace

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
