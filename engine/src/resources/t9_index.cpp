#include "msime/resources/t9_index.h"

#include <algorithm>

namespace msime {

namespace {

constexpr size_t kCommonWords = 20000;

struct Search {
    const Dictionary &english;
    KeyGrid grid;
    const GridInput &input;
    size_t limit;
    std::string letters;
    std::vector<const WordItem *> found;

    void collect() {
        if (letters.size() == input.codes.size()) {
            for (const auto *item : english.lookup_letters(letters, limit)) found.push_back(item);
            for (const auto *item : english.lookup(letters)) found.push_back(item);
            return;
        }
        const size_t position = letters.size();
        for (char letter = 'a'; letter <= 'z'; ++letter) {
            if (grid_code_of(grid, letter) != input.codes[position] || !input.allows(position, letter)) continue;
            letters.push_back(letter);
            if (english.has_prefix(letters)) collect();
            letters.pop_back();
        }
    }
};

} // namespace

int32_t T9Index::common_weight(const Dictionary &english) {
    if (weighed_ == &english && revision_ == english.revision()) return common_weight_;
    weighed_ = &english;
    revision_ = english.revision();
    common_weight_ = english.size() <= kCommonWords ? 1 : std::max(english.weight_at_rank(kCommonWords - 1), 1);
    return common_weight_;
}

std::vector<const WordItem *> T9Index::matches(const Dictionary &english, KeyGrid grid, const GridInput &input,
                                               size_t limit) {
    if (input.codes.empty()) return {};
    Search search{english, grid, input, limit, {}, {}};
    search.collect();
    std::vector<const WordItem *> &found = search.found;
    const size_t length = input.codes.size();
    const auto spelled = [&](const WordItem *item) { return item->key.size() == length && item->weight > 0; };
    const auto before = [&](const WordItem *a, const WordItem *b) {
        if (spelled(a) != spelled(b)) return spelled(a);
        if (a->weight != b->weight) return a->weight > b->weight;
        if (a->key.size() != b->key.size()) return a->key.size() < b->key.size();
        if (a->value != b->value) return a->value < b->value;
        return a->key < b->key;
    };
    std::sort(found.begin(), found.end(), before);
    found.erase(
        std::unique(found.begin(), found.end(),
                    [](const WordItem *a, const WordItem *b) { return a->key == b->key && a->value == b->value; }),
        found.end());
    if (found.size() > limit) found.resize(limit);
    return found;
}

} // namespace msime
