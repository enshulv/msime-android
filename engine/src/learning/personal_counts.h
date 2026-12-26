#pragma once

#include "msime/learning/user_dictionary.h"
#include "msime/types/learning_permit.h"

#include <cstddef>
#include <string>
#include <vector>

namespace msime {
namespace learning {

constexpr size_t kPersonalLimit = 200000;

struct PickedWord {
    std::string key;
    std::string text;
};

// Whether a word takes part in the personal counts: two characters or more, all Han.
bool counts_as_personal(const std::string &text);

// Adds `amount` to each word once, halving every count while the table is over `limit`.
void count_personal(const LearningPermit &permit, UserDictionary &user, const std::vector<PickedWord> &words,
                    int64_t amount, size_t limit = kPersonalLimit);

} // namespace learning
} // namespace msime
