#pragma once

#include "msime/learning/user_dictionary.h"
#include "msime/types/candidate.h"
#include "query/query.h"

#include <vector>

namespace msime {
namespace arrangement {

std::vector<Candidate> join_code_and_pinyin(std::vector<Candidate> code, std::vector<Candidate> pinyin,
                                            bool pinyin_first, DictionaryKind own, const Query &query);

} // namespace arrangement
} // namespace msime
