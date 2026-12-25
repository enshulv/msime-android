#include "msime/resources/t9_index.h"

#include "msime/resources/grid.h"

#include <algorithm>

namespace msime {

const std::vector<T9Index::Entry> &T9Index::entries(const Dictionary &english) {
    if (indexed_ == &english && revision_ == english.revision()) return by_code_;
    indexed_ = &english;
    revision_ = english.revision();
    by_code_.clear();
    by_code_.reserve(english.entries().size());
    for (const auto &item : english.entries()) {
        std::string code;
        code.reserve(item.key.size());
        bool valid = true;
        for (char ch : item.key) {
            if (ch >= 'a' && ch <= 'z') {
                char digit = grid_code_of(KeyGrid::NineKey, ch);
                if (!digit) {
                    valid = false;
                    break;
                }
                code.push_back(digit);
            } else {
                valid = false;
                break;
            }
        }
        if (valid && !code.empty()) by_code_.emplace_back(code, &item);
    }
    std::sort(by_code_.begin(), by_code_.end(), [](const auto &a, const auto &b) {
        if (a.first != b.first) return a.first < b.first;
        return a.second->weight > b.second->weight;
    });
    return by_code_;
}

} // namespace msime
