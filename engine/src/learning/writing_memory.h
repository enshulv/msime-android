#pragma once

#include "msime/learning/user_dictionary.h"
#include "msime/types/candidate.h"

#include <string>

namespace msime {
namespace learning {

std::string remembered_writing(const UserDictionary &user, const Candidate &candidate);
void remember_writing(UserDictionary &user, const Candidate &candidate, const std::string &writing);

} // namespace learning
} // namespace msime
