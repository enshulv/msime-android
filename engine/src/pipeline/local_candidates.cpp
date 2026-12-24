#include "pipeline/local_candidates.h"

#include "arrangement/arrangement.h"
#include "providers/providers.h"
#include "schemes/helpcode_split.h"

namespace msime {

namespace providers {
#define MSIME_MIXED(name, source_id, base, scale) std::vector<Offer> name(const Query &query);
#include "arrangement/mixed_rules.def"
#undef MSIME_MIXED
} // namespace providers

namespace pipeline {

LocalCandidates find_local(const Query &query, const ModeSet &modes, const Scheme &scheme, Lookup &lookup,
                           T9Index &t9) {
    LocalCandidates local;
    if (modes.query(query, local.candidates)) {
        local.taken_by_mode = true;
        return local;
    }

    local.helpcode = split_helpcode(query, scheme, local.pinyin);
    const std::string &pinyin = local.pinyin;
    std::vector<Candidate> found = arrangement::combine(lookup.find(query, scheme.read(query, pinyin)));
    arrangement::blend_pinyin_english(found, providers::pinyin_english(query, pinyin), static_cast<int>(pinyin.size()));
    arrangement::append_t9_english(found, providers::t9_english(query, t9),
                                   static_cast<int>(query.composition.keys.size()));
    if (scheme.ranks_lookup()) arrangement::rank(found);
    arrangement::apply_helpcode(found, local.helpcode, query.resources.helpcode);
    arrangement::place_completions(found);
    arrangement::apply_learned(found, query.resources.user);

    std::vector<Candidate> mixed;
#define MSIME_MIXED(name, source_id, base, scale)                                                                      \
    arrangement::place(mixed, query, providers::name(query), {source_id, base, scale});
#include "arrangement/mixed_rules.def"
#undef MSIME_MIXED
    local.candidates = arrangement::merge(std::move(mixed), std::move(found), query);
    return local;
}

CompositionReading read_composition(const LocalCandidates &local, const Scheme &scheme, const SessionOptions &options,
                                    uint64_t version) {
    if (local.taken_by_mode) return {{}, false, true, version};
    return {scheme.syllables(local.pinyin, options), local.helpcode.active, false, version};
}

} // namespace pipeline
} // namespace msime
