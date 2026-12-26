#pragma once

#include "msime/learning/user_dictionary.h"
#include "msime/types/candidate.h"
#include "msime/types/learning_permit.h"

#include <string>

namespace msime {
namespace learning {

std::string remembered_writing(const UserDictionary &user, const Candidate &candidate);
void remember_writing(const LearningPermit &permit, UserDictionary &user, const Candidate &candidate,
                      const std::string &writing);
void forget_writing(UserDictionary &user, const Candidate &candidate);

} // namespace learning
} // namespace msime
