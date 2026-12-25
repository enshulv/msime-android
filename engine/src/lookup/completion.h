#pragma once

#include "msime/learning/user_dictionary.h"
#include "msime/resources/dictionary.h"
#include "msime/types/candidate.h"

#include <optional>

namespace msime {

std::optional<Candidate> complete_long_word(const Candidate &first, const Dictionary &dict, const UserDictionary *user,
                                            int min_chars);

} // namespace msime
