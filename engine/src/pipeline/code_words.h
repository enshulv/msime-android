#pragma once

#include "msime/learning/user_dictionary.h"
#include "msime/resources/dictionary.h"

#include <cstdint>
#include <string>

namespace msime {
namespace pipeline {

bool add_code_word(UserDictionary &user, const Dictionary &table, const std::string &code, const std::string &text,
                   int64_t now);

} // namespace pipeline
} // namespace msime
