#pragma once

#include "msime/learning/user_dictionary.h"

#include <string>
#include <vector>

namespace msime {
namespace learning {

bool add_english_word(UserDictionary &user, const std::string &word);
std::vector<std::string> english_words(const UserDictionary &user, const std::string &lower_prefix);

} // namespace learning
} // namespace msime
