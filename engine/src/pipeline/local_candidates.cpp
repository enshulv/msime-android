#include "pipeline/local_candidates.h"

#include "arrangement/arrangement.h"
#include "arrangement/code_table.h"
#include "msime/date_formats.h"
#include "msime/lookup/wubi.h"
#include "msime/utf8.h"
#include "pipeline/english.h"
#include "pipeline/japanese.h"
#include "providers/providers.h"
#include "schemes/helpcode_split.h"

#include <algorithm>

namespace msime {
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

constexpr const char *kDateMenuSource = "datemenu";

Candidate date_menu_entry(const Candidate &format) {
    const std::string category = format.annotation;
    const std::string icon = category == "时间" ? "🕒" : "📅";
    Candidate entry = format;
    entry.text = icon + category;
    entry.source = kDateMenuSource;
    return entry;
}

bool is_lowercase_letters(const std::string &text) {
    return std::all_of(text.begin(), text.end(), [](char ch) { return ch >= 'a' && ch <= 'z'; });
}

MixedInput gather_mixed(const Query &query, const Scheme &scheme, const std::string &pinyin, bool helpcode,
                        std::vector<Candidate> words) {
    const std::string &keys = query.composition.keys;
    const int consumed = static_cast<int>(keys.size());
    MixedInput mixed;
    mixed.fallback = arrangement::raw_candidate(query);
    arrangement::MixedContext &context = mixed.context;
    context.input = to_lower_ascii(keys);
    context.readable = helpcode || scheme.readable(pinyin, query.options);
    context.complete_pinyin = scheme.completes(pinyin, query.options);
    context.english_first_page_count = query.options.cn_en_mixed_input_first_page_count;
    context.shortest_completion = static_cast<size_t>(query.options.cn_en_mixed_input_min_chars);
    context.date_leads = is_english_date_keyword(context.input);

    words.erase(std::remove_if(words.begin(), words.end(), [](const Candidate &c) { return c.source == source::kRaw; }),
                words.end());
    arrangement::MixedSources &sources = mixed.sources;
    sources.ordinary = std::move(words);
    if (query.composition.segmented) return mixed;

    const auto literal = arrangement::to_candidates(providers::literal(query), source::kRaw, consumed);
    if (!literal.empty()) sources.literal = literal.front();
    if (!query.options.mixed_candidates) return mixed;

    providers::Spelling spelling;
    if (is_lowercase_letters(keys)) {
        spelling.letters = keys;
        spelling.full = scheme.full_spelling(keys, query.options);
    }
    const auto candidates = [&](const std::vector<Offer> &offers, const char *source) {
        std::vector<Candidate> out = arrangement::to_candidates(offers, source, consumed);
        for (auto &candidate : out) {
            if (candidate.key.empty()) candidate.key = keys;
        }
        return out;
    };
    for (const auto &offer : providers::quick_phrase(query)) {
        auto &target = offer.affinity > 0 ? sources.phrases : sources.phrase_hints;
        target.push_back(candidates({offer}, source::kQuickPhrase).front());
    }
    sources.dates = candidates(providers::date_time(query, spelling), source::kDateTime);
    if (query.options.date_time_menu && !sources.dates.empty())
        sources.date_menu = date_menu_entry(sources.dates.front());
    sources.english = candidates(providers::english(query, spelling), source::kEnglish);
    arrangement::apply_learned(sources.english, query.resources.user);
    sources.emoji = candidates(providers::emoji(query, spelling), source::kEmoji);
    sources.kaomoji = candidates(providers::kaomoji(query, spelling), source::kKaomoji);
    return mixed;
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
    arrangement::append_t9_english(found, providers::t9_english(query, t9),
                                   static_cast<int>(query.composition.keys.size()));
    if (scheme.ranks_lookup()) arrangement::rank(found);
    arrangement::apply_helpcode(found, local.helpcode, query.resources.helpcode);
    arrangement::apply_learned(found, query.resources.user);
    if (!local.helpcode.active) lookup.complete(query, reading, arrangement::leader(found), found);
    arrangement::place_completions(found);
    arrangement::rank(found);

    if (query.traits.mixes_local && query.options.mode == InputMode::Chinese) {
        local.mixed = gather_mixed(query, scheme, pinyin, local.helpcode.active, std::move(found));
        return local;
    }
    std::vector<Candidate> literal = arrangement::to_candidates(providers::literal(query), source::kRaw,
                                                                static_cast<int>(query.composition.keys.size()));
    local.candidates = std::move(literal);
    local.candidates.insert(local.candidates.end(), found.begin(), found.end());
    if (local.candidates.empty()) local.candidates.push_back(arrangement::raw_candidate(query));
    return local;
}

std::vector<Candidate> present(const LocalCandidates &local, const arrangement::ExternalList &externals,
                               const Composition &composition, const Scheme &scheme, const SessionOptions &options) {
    if (composition.empty() || scheme.exclusive(options)) return local.candidates;
    const int consumed = static_cast<int>(composition.raw().size());
    if (!local.mixed) {
        std::vector<Candidate> shown = local.candidates;
        externals.insert_into(shown, composition.version(), consumed);
        return shown;
    }
    arrangement::MixedSources sources = local.mixed->sources;
    externals.add_to(sources, composition.version(), consumed);
    return arranged(*local.mixed, std::move(sources));
}

std::vector<Candidate> arranged(const MixedInput &mixed, arrangement::MixedSources sources) {
    std::vector<Candidate> shown = arrangement::arrange(std::move(sources), mixed.context);
    if (shown.empty()) shown.push_back(mixed.fallback);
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
