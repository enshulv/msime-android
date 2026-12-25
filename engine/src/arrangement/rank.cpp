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
        if (!seen.insert(candidate.text).second) continue;
        deduped.push_back(std::move(candidate));
        if (deduped.size() >= limit) break;
    }
    candidates = std::move(deduped);
}

} // namespace arrangement
} // namespace msime
