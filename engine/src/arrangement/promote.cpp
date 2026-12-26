#include "arrangement/promote.h"

#include <algorithm>

namespace msime {
namespace arrangement {

namespace {

constexpr size_t kPromotedRank = 2;
constexpr const char *kSelectorLabel = "Jev";

} // namespace

void promote(std::vector<Candidate> &candidates, const std::string &chosen, const std::vector<std::string> &pool) {
    std::vector<size_t> slots;
    size_t rank = 0;
    bool found = false;
    for (size_t i = 0; i < candidates.size(); ++i) {
        const Candidate &candidate = candidates[i];
        if (candidate.fixed_position != 0) continue;
        if (std::find(pool.begin(), pool.end(), candidate.text) == pool.end()) continue;
        if (!found && candidate.text == chosen) {
            rank = slots.size();
            found = true;
        }
        slots.push_back(i);
    }
    if (!found) return;
    candidates[slots[rank]].annotation = kSelectorLabel;
    for (size_t at = rank; at > kPromotedRank; --at) std::swap(candidates[slots[at]], candidates[slots[at - 1]]);
}

} // namespace arrangement
} // namespace msime
