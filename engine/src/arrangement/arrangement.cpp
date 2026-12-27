#include "arrangement/arrangement.h"

#include "msime/utf8.h"

#include <algorithm>
#include <cmath>
#include <iterator>
#include <tuple>
#include <unordered_map>

namespace msime {
namespace arrangement {

namespace {

constexpr size_t kFirstPage = 6;
constexpr size_t kCompletionContextLimit = 128;
constexpr double kCompletionStep = 0.001;

ExternalOrder order_of(const std::string &source) {
    return CandidateSource(source).traits().external_order;
}

size_t second_position(const std::vector<Candidate> &candidates, size_t after_seconds) {
    if (candidates.empty()) return 0;
    if (after_seconds) return std::min(after_seconds, candidates.size());
    size_t at = 1;
    while (at < candidates.size() && candidates[at].source == Source::DateTime) ++at;
    return at;
}

} // namespace

Candidate date_menu_entry(const Candidate &format) {
    Candidate entry = format;
    entry.text = (format.annotation == "时间" ? "🕒" : "📅") + format.annotation;
    entry.source = Source::DateMenu;
    return entry;
}

std::vector<Candidate> to_candidates(const std::vector<Offer> &offers, Source source, int consumed) {
    std::vector<Candidate> out;
    out.reserve(offers.size());
    for (const auto &offer : offers) {
        Candidate row;
        row.text = offer.text;
        row.key = offer.key;
        row.source = source;
        row.annotation = offer.annotation;
        row.consumed_raw = consumed;
        row.weight = offer.weight;
        row.beyond_typed = offer.beyond_typed;
        out.push_back(std::move(row));
    }
    return out;
}

Candidate raw_candidate(const CompositionView &composition) {
    const int length = static_cast<int>(composition.keys.size());
    Candidate row;
    row.text = composition.literal();
    row.key = composition.keys;
    row.source = Source::Raw;
    row.consumed_raw = length;
    return row;
}

void rank(std::vector<Candidate> &candidates) {
    rank_candidates(candidates, kListLimit);
}

std::vector<Candidate> combine(std::vector<CandidateGroup> groups) {
    std::vector<Candidate> out;
    for (auto &group : groups) {
        if (group.trim) rank(group.candidates);
        for (auto &candidate : group.candidates) {
            if (candidate.whole) candidate.score += group.whole_bonus;
            out.push_back(std::move(candidate));
        }
    }
    return out;
}

void place_completions(std::vector<Candidate> &candidates) {
    std::vector<Candidate> completions;
    std::vector<Candidate> rest;
    for (auto &candidate : candidates) {
        if (candidate.source == Source::Completion)
            completions.push_back(std::move(candidate));
        else
            rest.push_back(std::move(candidate));
    }
    if (!completions.empty()) {
        rank_candidates(rest, kCompletionContextLimit);
        const double top_score = rest.empty() ? 0.0 : rest.front().score;
        for (size_t i = 0; i < completions.size(); ++i) {
            completions[i].score = top_score - kCompletionStep * static_cast<double>(i + 1);
        }
        const auto after_top = rest.empty() ? rest.end() : rest.begin() + 1;
        rest.insert(after_top, std::make_move_iterator(completions.begin()),
                    std::make_move_iterator(completions.end()));
    }
    candidates = std::move(rest);
}

void apply_learned(std::vector<Candidate> &candidates, const UserDictionary *user) {
    if (!user) return;
    const auto record_of = [user](const Candidate &candidate) {
        return user->find(dictionary_kind_of(candidate), candidate.key,
                          candidate.word.empty() ? candidate.text : candidate.word);
    };
    candidates.erase(std::remove_if(candidates.begin(), candidates.end(),
                                    [&](const Candidate &candidate) {
                                        return user->deleted(dictionary_kind_of(candidate), candidate.key,
                                                             candidate.word.empty() ? candidate.text : candidate.word);
                                    }),
                     candidates.end());
    for (auto &candidate : candidates) {
        const UserWord *word = record_of(candidate);
        if (!word) continue;
        candidate.is_user = true;
        if (candidate.weight == 0 && word->origin != learning::Origin::Learned &&
            candidate.source.traits().relearned == Relearned::BecomesUser) {
            candidate.source.relabel_as_user();
        }
    }
}

std::string sole_code_word(const std::vector<Candidate> &candidates, const std::string &code) {
    std::string word;
    size_t found = 0;
    for (const auto &candidate : candidates) {
        if (!from_code_table(candidate) || candidate.key != code) continue;
        word = candidate.text;
        ++found;
    }
    return found == 1 ? word : std::string();
}

void apply_order(std::vector<Candidate> &candidates, const std::vector<std::string> &texts) {
    std::vector<size_t> slots;
    std::vector<Candidate> picked;
    for (const auto &text : texts) {
        const auto found = std::find_if(candidates.begin(), candidates.end(), [&](const Candidate &candidate) {
            return candidate.whole && candidate.text == text;
        });
        if (found == candidates.end()) continue;
        slots.push_back(static_cast<size_t>(found - candidates.begin()));
        picked.push_back(*found);
    }
    std::sort(slots.begin(), slots.end());
    for (size_t i = 0; i < slots.size(); ++i) candidates[slots[i]] = std::move(picked[i]);
}

void place_sentence(std::vector<Candidate> &candidates, const Candidate &row) {
    const auto is_sentence = [](const Candidate &candidate) { return candidate.source == Source::Sentence; };
    const auto lattice = std::find_if(candidates.begin(), candidates.end(), is_sentence);
    const auto same = std::find_if(candidates.begin(), candidates.end(), [&](const Candidate &candidate) {
        return candidate.whole && candidate.text == row.text;
    });
    if (same != candidates.end()) {
        if (!is_sentence(*same)) return;
        same->annotation += row.annotation;
        std::rotate(lattice, same, same + 1);
        return;
    }
    const auto at = lattice != candidates.end()
                        ? lattice
                        : std::find_if(candidates.begin(), candidates.end(),
                                       [](const Candidate &candidate) { return !candidate.whole; });
    candidates.insert(at, row);
}

void insert_external(std::vector<Candidate> &candidates, std::vector<External> externals, int consumed) {
    std::sort(externals.begin(), externals.end(), [](const External &a, const External &b) {
        const ExternalOrder first = order_of(a.source);
        const ExternalOrder second = order_of(b.source);
        return std::tie(a.placement, first, a.source) < std::tie(b.placement, second, b.source);
    });
    size_t after_seconds = 0;
    for (const auto &external : externals) {
        const bool present = std::any_of(candidates.begin(), candidates.end(),
                                         [&](const Candidate &c) { return c.text == external.text; });
        if (present || external.placement == ExternalPlacement::Promote) continue;
        size_t at = external.placement == ExternalPlacement::PageEnd ? std::min(candidates.size(), kFirstPage - 1)
                                                                     : second_position(candidates, after_seconds);
        const bool follows_english = external.placement == ExternalPlacement::Second && !after_seconds &&
                                     order_of(external.source) != ExternalOrder::Cloud && at < candidates.size() &&
                                     candidates[at].source == Source::English;
        if (follows_english) ++at;
        Candidate row;
        row.text = external.text;
        row.key = external.key;
        row.source = CandidateSource(external.source);
        row.annotation = external.annotation;
        row.consumed_raw = consumed;
        candidates.insert(candidates.begin() + static_cast<std::ptrdiff_t>(at), std::move(row));
        if (external.placement == ExternalPlacement::Second) after_seconds = at + 1;
    }
    limit_list(candidates, kListLimit);
}

void raise_added(std::vector<Candidate> &candidates) {
    if (candidates.size() <= kFirstPage) return;
    const auto rest = std::stable_partition(candidates.begin() + kFirstPage, candidates.end(),
                                            [](const Candidate &c) { return c.spelled_out && c.fixed_position <= 0; });
    const auto found = static_cast<size_t>(rest - (candidates.begin() + kFirstPage));
    const size_t raised = std::min(found, kFirstPage - 1);
    if (raised == 0) return;
    std::rotate(candidates.begin() + static_cast<std::ptrdiff_t>(kFirstPage - raised), candidates.begin() + kFirstPage,
                candidates.begin() + static_cast<std::ptrdiff_t>(kFirstPage + raised));
}

bool leads_with_word(const std::vector<Candidate> &candidates) {
    return !candidates.empty() && candidates.front().source != Source::Raw;
}

} // namespace arrangement
} // namespace msime
