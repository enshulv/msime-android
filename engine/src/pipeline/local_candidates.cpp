#include "pipeline/local_candidates.h"

#include "arrangement/arrangement.h"
#include "arrangement/code_table.h"
#include "msime/lookup/wubi.h"
#include "pipeline/english.h"
#include "pipeline/japanese.h"
#include "providers/providers.h"
#include "schemes/helpcode_split.h"

namespace msime {

namespace providers {
#define MSIME_MIXED(name, source_id, base, scale) std::vector<Offer> name(const Query &query);
#include "arrangement/mixed_rules.def"
#undef MSIME_MIXED
} // namespace providers

namespace pipeline {

namespace {

void add_code_hints(std::vector<Candidate> &candidates, const Dictionary &wubi) {
    for (auto &candidate : candidates) {
        if (candidate.source == source::kSentence) continue;
        std::string code = wubi_full_code(candidate.text, wubi);
        if (!code.empty()) candidate.annotation = std::move(code);
    }
}

std::vector<Candidate> find_code_table(const Query &query, const Reading &reading, Lookup &lookup) {
    std::vector<Candidate> pinyin;
    if (reading.with_pinyin) {
        Reading spelled;
        spelled.kind = Reading::Kind::Pinyin;
        spelled.input = reading.input;
        pinyin = arrangement::combine(lookup.find(query, spelled));
        arrangement::rank(pinyin);
        lookup.complete(query, spelled, arrangement::leader(pinyin), pinyin);
        arrangement::place_completions(pinyin);
        arrangement::apply_learned(pinyin, query.resources.user);
        arrangement::rank(pinyin);
        if (query.options.wubi_code_hint && query.resources.wubi) add_code_hints(pinyin, *query.resources.wubi);
    }
    return arrangement::join_code_and_pinyin(arrangement::combine(lookup.find(query, reading)), std::move(pinyin),
                                             reading.pinyin_first, query);
}

} // namespace

LocalCandidates find_local(const Query &query, const ModeSet &modes, const Scheme &scheme, Lookup &lookup, T9Index &t9,
                           const HelpcodeSplit &previous) {
    if (auto taken = find_japanese(query, modes, lookup, t9)) return std::move(*taken);
    LocalCandidates local;
    if (modes.query(query, local.candidates)) {
        local.taken_by_mode = true;
        if (query.options.mode == InputMode::English && !query.traits.grid_english) {
            finish_english(query, lookup, local.candidates);
        }
        local.helpcode = previous;
        return local;
    }
    if (scheme.exclusive(query.options)) {
        Conversion conversion = lookup.convert(query, scheme.read(query, {}));
        local.candidates = std::move(conversion.candidates);
        local.segments = std::move(conversion.segments);
        return local;
    }

    local.helpcode = split_helpcode(query, scheme, local.pinyin);
    const std::string &pinyin = local.pinyin;
    const Reading reading = scheme.read(query, pinyin);
    if (reading.kind == Reading::Kind::Code) {
        local.candidates = find_code_table(query, reading, lookup);
        return local;
    }
    std::vector<Candidate> found = arrangement::combine(lookup.find(query, reading));
    arrangement::blend_pinyin_english(found, providers::pinyin_english(query, pinyin), static_cast<int>(pinyin.size()));
    arrangement::append_t9_english(found, providers::t9_english(query, t9),
                                   static_cast<int>(query.composition.keys.size()));
    if (scheme.ranks_lookup()) arrangement::rank(found);
    arrangement::apply_helpcode(found, local.helpcode, query.resources.helpcode);
    arrangement::apply_learned(found, query.resources.user);
    if (!local.helpcode.active) lookup.complete(query, reading, arrangement::leader(found), found);
    arrangement::place_completions(found);

    std::vector<Candidate> mixed;
#define MSIME_MIXED(name, source_id, base, scale)                                                                      \
    arrangement::place(mixed, query, providers::name(query), {source_id, base, scale});
#include "arrangement/mixed_rules.def"
#undef MSIME_MIXED
    local.candidates = arrangement::merge(std::move(mixed), std::move(found), query);
    return local;
}

std::vector<Candidate> present(const LocalCandidates &local, const arrangement::ExternalList &externals,
                               const Composition &composition, const Scheme &scheme, const SessionOptions &options) {
    std::vector<Candidate> shown = local.candidates;
    if (composition.empty() || scheme.exclusive(options)) return shown;
    externals.insert_into(shown, composition.version(), static_cast<int>(composition.raw().size()));
    return shown;
}

CompositionReading read_composition(const LocalCandidates &local, const Scheme &scheme, const SessionOptions &options,
                                    uint64_t version) {
    if (local.taken_by_mode) return {{}, false, true, version};
    return {scheme.syllables(local.pinyin, options), local.helpcode.active, false, version};
}

std::string spelled_preedit(const std::vector<Candidate> &candidates, std::string preedit) {
    for (const auto &candidate : candidates) {
        if (candidate.source == source::kRaw) continue;
        return candidate.spelling.empty() ? preedit : candidate.spelling;
    }
    return preedit;
}

} // namespace pipeline
} // namespace msime
