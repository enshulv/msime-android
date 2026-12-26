#include "msime/resources/t9_index.h"

#include "msime/resources/grid.h"

#include <algorithm>

namespace msime {

namespace {

struct Search {
    const Dictionary &english;
    const std::string &digits;
    size_t limit;
    std::string letters;
    std::vector<const WordItem *> found;

    void collect() {
        if (letters.size() == digits.size()) {
            for (const auto *item : english.lookup_letters(letters, limit)) found.push_back(item);
            return;
        }
        for (char letter = 'a'; letter <= 'z'; ++letter) {
            if (grid_code_of(KeyGrid::NineKey, letter) != digits[letters.size()]) continue;
            letters.push_back(letter);
            if (english.has_prefix(letters)) collect();
            letters.pop_back();
        }
    }
};

std::string digits_of(const std::string &word) {
    std::string code;
    code.reserve(word.size());
    for (char letter : word) code.push_back(grid_code_of(KeyGrid::NineKey, letter));
    return code;
}

} // namespace

std::vector<const WordItem *> T9Index::matches(const Dictionary &english, const std::string &digits,
                                               size_t limit) const {
    if (digits.empty()) return {};
    Search search{english, digits, limit, {}, {}};
    search.collect();
    std::vector<const WordItem *> &found = search.found;
    std::sort(found.begin(), found.end(), [](const WordItem *a, const WordItem *b) {
        if (a->weight != b->weight) return a->weight > b->weight;
        const std::string left = digits_of(a->key);
        const std::string right = digits_of(b->key);
        if (left != right) return left < right;
        return a->value < b->value;
    });
    if (found.size() > limit) found.resize(limit);
    return found;
}

} // namespace msime
