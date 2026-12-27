#include "neural/rerank_cache.h"
#include "support.h"

#include <string>
#include <vector>

using msime::neural::RerankCache;
using Scores = std::vector<float>;

namespace {

int computed = 0;

Scores ask(RerankCache &cache, const std::string &context, const std::vector<std::string> &candidates,
           const Scores &answer) {
    return cache.scores(context, candidates, [&] {
        ++computed;
        return answer;
    });
}

void a_hit_returns_exactly_what_the_miss_computed() {
    RerankCache cache;
    computed = 0;
    const Scores first = ask(cache, "前文", {"甲", "乙"}, {-0.25f, -1.5f});
    const Scores again = ask(cache, "前文", {"甲", "乙"}, {9.0f, 9.0f});
    CHECK(computed == 1);
    CHECK((first == Scores{-0.25f, -1.5f}));
    CHECK(again == first);
}

void anything_the_scores_depend_on_misses() {
    RerankCache cache;
    computed = 0;
    ask(cache, "前文", {"甲", "乙"}, {1.0f, 2.0f});
    ask(cache, "别的前文", {"甲", "乙"}, {1.0f, 2.0f});
    ask(cache, "前文", {"乙", "甲"}, {2.0f, 1.0f});
    ask(cache, "前文", {"甲", "丙"}, {1.0f, 3.0f});
    ask(cache, "前文", {"甲乙"}, {4.0f});
    CHECK(computed == 5);
    RerankCache other;
    CHECK((ask(other, "前文", {"甲", "乙"}, {7.0f, 8.0f}) == Scores{7.0f, 8.0f}));
}

void a_cancelled_run_is_not_remembered() {
    RerankCache cache;
    computed = 0;
    CHECK(ask(cache, "", {"甲"}, {}).empty());
    CHECK((ask(cache, "", {"甲"}, {1.0f}) == Scores{1.0f}));
    CHECK(computed == 2);
}

void the_oldest_entry_leaves_first() {
    RerankCache cache;
    computed = 0;
    for (size_t i = 0; i <= RerankCache::kCapacity; ++i) ask(cache, std::to_string(i), {"甲"}, {1.0f});
    ask(cache, std::to_string(RerankCache::kCapacity), {"甲"}, {1.0f});
    CHECK(computed == static_cast<int>(RerankCache::kCapacity) + 1);
    ask(cache, "0", {"甲"}, {1.0f});
    CHECK(computed == static_cast<int>(RerankCache::kCapacity) + 2);
}

} // namespace

int main() {
    a_hit_returns_exactly_what_the_miss_computed();
    anything_the_scores_depend_on_misses();
    a_cancelled_run_is_not_remembered();
    the_oldest_entry_leaves_first();
    return report();
}
