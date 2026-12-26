#include "pipeline/japanese.h"
#include "msime/types/scheme_traits.h"

#include "arrangement/japanese.h"
#include "learning/japanese_order.h"
#include "lookup/japanese.h"
#include "query/japanese_input.h"
#include "schemes/scheme.h"

namespace msime {
namespace pipeline {

namespace {

LocalCandidates japanese(const Query &query, size_t prefix) {
    const JapaneseReading reading = japanese_reading(query.options, query.composition, prefix);
    LocalCandidates local;
    local.taken_by_mode = true;
    if (reading.keys.empty()) return local;
    const JapaneseDictionary *dictionary = query.resources.japanese;
    const JapaneseMatches matches =
        dictionary && dictionary->loaded() ? match_japanese(*dictionary, reading) : JapaneseMatches{};
    local.candidates = arrangement::order_japanese(matches, reading);
    for (const auto &part : reading.kana) local.kana += part;
    if (query.resources.user) learning::arrange_japanese(local.candidates, *query.resources.user, reading);
    if (local.candidates.empty()) {
        Candidate row;
        row.text = reading.keys;
        row.key = reading.keys;
        row.source = Source::Raw;
        row.consumed_raw = reading.consumed_all;
        local.candidates.push_back(std::move(row));
    }
    return local;
}

LocalCandidates pinyin_behind_guide(const Query &query, const ModeSet &modes, Lookup &lookup, T9Index &t9) {
    static const NamedScheme stand_in = make_scheme_behind_guide();
    static const std::vector<FixedSpan> nothing_fixed;
    const std::string keys = query.composition.keys.substr(1);
    const std::string typed = query.composition.literal().substr(1);
    SessionOptions options = query.options;
    options.mode = InputMode::Chinese;
    options.scheme = stand_in.name;
    LocalCandidates local;
    if (!keys.empty()) {
        CompositionView behind{keys, typed, kCaretAtEnd, nothing_fixed};
        behind.listing = query.composition.listing;
        const Query inner{behind, options, traits_of(stand_in.name), query.resources, query.now};
        local = find_local(inner, modes, *stand_in.scheme, lookup, t9, {});
        if (local.mixed) local.candidates = arranged(*local.mixed, local.mixed->sources);
        local.mixed.reset();
        for (auto &candidate : local.candidates) ++candidate.consumed_raw;
    }
    local.taken_by_mode = true;
    local.helpcode = {};
    return local;
}

} // namespace

std::optional<LocalCandidates> find_japanese(const Query &query, const ModeSet &modes, Lookup &lookup, T9Index &t9) {
    if (const auto prefix = japanese_prefix(query.options, query.composition)) return japanese(query, *prefix);
    if (temporary_chinese(query.options, query.composition)) return pinyin_behind_guide(query, modes, lookup, t9);
    return std::nullopt;
}

} // namespace pipeline
} // namespace msime
