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

constexpr size_t kListLimit = 96;
constexpr size_t kFirstPage = 6;
constexpr size_t kCompletionContextLimit = 128;
constexpr double kCompletionStep = 0.001;
constexpr double kHelpcodeBonus = 100.0;
constexpr SourceRule kPinyinEnglish{source::kEnglish, 0.2, 0.25};
constexpr SourceRule kT9English{source::kEnglish, 0.1, 0.25};

struct ExternalRank {
    const char *source;
    int rank;
};

constexpr ExternalRank kExternalRanks[] = {{"cloud", 0}, {"ai", 1}};

int rank_of(const std::string &source) {
    for (const auto &entry : kExternalRanks) {
        if (source == entry.source) return entry.rank;
    }
    return static_cast<int>(std::size(kExternalRanks));
}

size_t second_position(const std::vector<Candidate> &candidates, size_t after_seconds) {
    if (candidates.empty()) return 0;
    if (after_seconds) return std::min(after_seconds, candidates.size());
    size_t at = 1;
    while (at < candidates.size() && candidates[at].source == source::kDateTime) ++at;
    return at;
}

Candidate from_offer(const Offer &offer, const SourceRule &rule, int consumed) {
    return Candidate{
        offer.text, offer.key,    rule.source, offer.annotation, rule.base + rule.scale * offer.affinity, consumed,
        true,       offer.weight, false};
}

bool helpcode_matches(const HelpcodeTable &table, const std::string &code, const std::u32string &text) {
    const std::string &first = table.code_of(utf32_to_utf8(std::u32string(1, text.front())));
    const std::string &last = table.code_of(utf32_to_utf8(std::u32string(1, text.back())));
    if (code.size() == 1) {
        if (text.size() == 1) return first.find(code[0]) != std::string::npos;
        return (!first.empty() && first[0] == code[0]) || (!last.empty() && last[0] == code[0]);
    }
    if (text.size() == 1) return first.size() >= 2 && first[0] == code[0] && first[1] == code[1];
    return !first.empty() && !last.empty() && first[0] == code[0] && last[0] == code[1];
}

} // namespace

void blend_pinyin_english(std::vector<Candidate> &candidates, const std::vector<Offer> &offers, int consumed) {
    std::unordered_map<std::string, size_t> index;
    for (size_t i = 0; i < candidates.size(); ++i) index.emplace(candidates[i].text, i);
    for (const auto &offer : offers) {
        Candidate candidate = from_offer(offer, kPinyinEnglish, consumed);
        auto found = index.find(candidate.text);
        if (found == index.end()) {
            index.emplace(candidate.text, candidates.size());
            candidates.push_back(std::move(candidate));
        } else if (candidate.score > candidates[found->second].score) {
            candidates[found->second] = std::move(candidate);
        }
    }
}

void append_t9_english(std::vector<Candidate> &candidates, const std::vector<Offer> &offers, int consumed) {
    for (const auto &offer : offers) candidates.push_back(from_offer(offer, kT9English, consumed));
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

void apply_helpcode(std::vector<Candidate> &candidates, const HelpcodeSplit &split, const HelpcodeTable *table) {
    if (!split.active || !table || split.code.empty() || candidates.empty()) return;
    const bool strict = split.code.size() > 1;
    std::vector<Candidate> adjusted;
    adjusted.reserve(candidates.size());
    for (auto &candidate : candidates) {
        if (candidate.text.empty()) continue;
        const std::u32string text = utf8_to_utf32(candidate.text);
        if (text.empty()) continue;
        if (helpcode_matches(*table, split.code, text)) {
            candidate.score += kHelpcodeBonus;
            candidate.annotation = candidate.annotation.empty() ? "辅" : candidate.annotation + " 辅";
        } else if (strict) {
            continue;
        }
        adjusted.push_back(std::move(candidate));
    }
    if (!adjusted.empty()) candidates = std::move(adjusted);
}

void place_completions(std::vector<Candidate> &candidates) {
    std::vector<Candidate> completions;
    std::vector<Candidate> rest;
    for (auto &candidate : candidates) {
        if (candidate.source == source::kCompletion)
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
    if (!user || user->empty()) return;
    for (auto &candidate : candidates) {
        if (candidate.is_user || candidate.key.empty() || candidate.text.empty()) continue;
        int32_t learned = user->weight_of(candidate.key, candidate.text);
        if (learned > 0) {
            candidate.score += 2.0 + 2.5 * std::log10(static_cast<double>(learned) + 1.0);
            candidate.is_user = true;
        }
    }
}

void place(std::vector<Candidate> &mixed, const Query &query, const std::vector<Offer> &offers,
           const SourceRule &rule) {
    for (const auto &offer : offers) {
        Candidate candidate = from_offer(offer, rule, static_cast<int>(query.composition.keys.size()));
        candidate.key = query.composition.keys;
        mixed.push_back(std::move(candidate));
    }
}

std::vector<Candidate> merge(std::vector<Candidate> mixed, std::vector<Candidate> main, const Query &query) {
    for (auto &candidate : main) mixed.push_back(std::move(candidate));
    if (mixed.empty()) {
        mixed.push_back(Candidate{query.composition.literal(), query.composition.keys, source::kRaw, "", 0.0,
                                  static_cast<int>(query.composition.keys.size()), true, 0, false});
    }
    rank(mixed);
    return mixed;
}

std::string sole_code_word(const std::vector<Candidate> &candidates, const std::string &code) {
    std::string word;
    size_t found = 0;
    for (const auto &candidate : candidates) {
        const bool listed = candidate.source == source::kQuanpin || candidate.source == source::kUser;
        if (!listed || candidate.key != code) continue;
        word = candidate.text;
        ++found;
    }
    return found == 1 ? word : std::string();
}

void insert_external(std::vector<Candidate> &candidates, std::vector<External> externals, int consumed) {
    std::sort(externals.begin(), externals.end(), [](const External &a, const External &b) {
        const int first = rank_of(a.source);
        const int second = rank_of(b.source);
        return std::tie(a.placement, first, a.source) < std::tie(b.placement, second, b.source);
    });
    size_t after_seconds = 0;
    for (const auto &external : externals) {
        const bool present = std::any_of(candidates.begin(), candidates.end(),
                                         [&](const Candidate &c) { return c.text == external.text; });
        if (present) continue;
        size_t at = external.placement == ExternalPlacement::PageEnd ? std::min(candidates.size(), kFirstPage - 1)
                                                                     : second_position(candidates, after_seconds);
        const bool follows_english = external.placement == ExternalPlacement::Second && !after_seconds &&
                                     external.source != kExternalRanks[0].source && at < candidates.size() &&
                                     candidates[at].source == source::kEnglish;
        if (follows_english) ++at;
        candidates.insert(
            candidates.begin() + static_cast<std::ptrdiff_t>(at),
            Candidate{external.text, "", external.source, external.annotation, 0.0, consumed, true, 0, false});
        if (external.placement == ExternalPlacement::Second) after_seconds = at + 1;
    }
    if (candidates.size() > kListLimit) candidates.resize(kListLimit);
}

} // namespace arrangement
} // namespace msime
