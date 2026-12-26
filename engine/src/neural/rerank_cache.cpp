#include "rerank_cache.h"

#include <algorithm>

namespace msime {
namespace neural {

std::vector<float> RerankCache::scores(const std::string &context, const std::vector<std::string> &candidates,
                                       const std::function<std::vector<float>()> &compute) {
    const auto found = std::find_if(entries_.begin(), entries_.end(), [&](const Entry &entry) {
        return entry.context == context && entry.candidates == candidates;
    });
    if (found != entries_.end()) return found->scores;
    std::vector<float> computed = compute();
    if (computed.empty()) return computed;
    if (entries_.size() == kCapacity) entries_.pop_front();
    entries_.push_back({context, candidates, computed});
    return computed;
}

} // namespace neural
} // namespace msime
