#include "arrangement/arrangement.h"

#include "msime/utf8.h"

#include <algorithm>
#include <functional>
#include <map>
#include <unordered_set>
#include <utility>

namespace msime {
namespace arrangement {

namespace {

constexpr size_t kWordsPerLength = 2;

bool ranks_before(const Candidate &a, const Candidate &b) {
    if (a.whole != b.whole) return a.whole > b.whole;
    if (a.score != b.score) return a.score > b.score;
    if (a.weight != b.weight) return a.weight > b.weight;
    return a.text < b.text;
}

} // namespace

const Candidate *leader(const std::vector<Candidate> &candidates) {
    const auto first = std::min_element(candidates.begin(), candidates.end(), ranks_before);
    return first == candidates.end() ? nullptr : &*first;
}

void rank_candidates(std::vector<Candidate> &candidates, size_t limit) {
    // Candidates covering the whole input come first; partial-prefix candidates
    // (which leave the remainder in the composition) follow.
    std::stable_sort(candidates.begin(), candidates.end(), ranks_before);
    std::vector<Candidate> deduped;
    std::unordered_set<std::string> seen;
    deduped.reserve(std::min(candidates.size(), limit));
    for (auto &candidate : candidates) {
        if (deduped.size() >= limit && !candidate.added) continue;
        if (!seen.insert(candidate.text).second) continue;
        deduped.push_back(std::move(candidate));
    }
    candidates = std::move(deduped);
}

void list_longer_words_first(std::vector<Candidate> &candidates) {
    if (candidates.empty() || !(candidates.front().source == Source::Sentence)) return;
    const auto partial = std::stable_partition(candidates.begin(), candidates.end(),
                                               [](const Candidate &candidate) { return candidate.whole; });
    std::map<int, size_t, std::greater<>> listed;
    std::vector<Candidate> deferred;
    auto rest = partial;
    for (auto it = partial; it != candidates.end(); ++it) {
        if (utf8_char_count(it->text) > 1 && listed[it->consumed_raw]++ < kWordsPerLength) {
            if (rest != it) *rest = std::move(*it);
            ++rest;
        } else {
            deferred.push_back(std::move(*it));
        }
    }
    std::move(deferred.begin(), deferred.end(), rest);
    std::stable_sort(partial, rest,
                     [](const Candidate &a, const Candidate &b) { return a.consumed_raw > b.consumed_raw; });
}

void limit_list(std::vector<Candidate> &candidates, size_t limit) {
    if (candidates.size() <= limit) return;
    size_t counted = static_cast<size_t>(
        std::count_if(candidates.begin(), candidates.end(), [](const Candidate &c) { return c.fixed_position > 0; }));
    candidates.erase(
        std::remove_if(candidates.begin(), candidates.end(),
                       [&](const Candidate &c) { return c.fixed_position <= 0 && counted++ >= limit && !c.added; }),
        candidates.end());
}

} // namespace arrangement
} // namespace msime
