#pragma once

#include "msime/learning/user_dictionary.h"
#include "msime/types/learning_permit.h"

#include <string>
#include <vector>

namespace msime {
namespace learning {

bool add_english_word(const LearningPermit &permit, UserDictionary &user, const std::string &word, int64_t now);
std::vector<const UserWord *> english_words(const UserDictionary &user, const std::string &lower_prefix);

} // namespace learning
} // namespace msime
