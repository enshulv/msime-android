#pragma once

#include "msime/learning/user_dictionary.h"
#include "msime/types/candidate.h"

#include <string>
#include <vector>

namespace msime {
namespace arrangement {

void mark_fixed(std::vector<Candidate> &list, const UserDictionary *user, const std::string &input, DictionaryKind own);

void place_fixed(std::vector<Candidate> &list);

} // namespace arrangement
} // namespace msime
