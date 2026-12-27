#include "arrangement/arrangement.h"

#include <algorithm>
#include <unordered_set>

namespace msime {
namespace arrangement {

namespace {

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
