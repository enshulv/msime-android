#pragma once

#include "msime/learning/user_dictionary.h"
#include "msime/types/candidate.h"

#include <optional>
#include <string>
#include <vector>

namespace msime {
namespace learning {

std::string stored_text(const std::vector<Candidate> &candidates, const std::string &text);
bool is_builtin_source(const std::string &source);
Candidate picked_candidate(const std::vector<Candidate> &candidates, size_t index, std::optional<HanEdge> edge);
void record_selection(UserDictionary &user, const Candidate &candidate, const std::string &raw);
bool pin_listed(UserDictionary &user, const std::vector<Candidate> &candidates, const std::string &text,
                const std::string &raw);
bool may_delete(const std::vector<Candidate> &candidates, const std::string &text);
bool remove_word(UserDictionary &user, const std::string &text);
bool add_word(UserDictionary &user, const std::string &key, const std::string &text);

} // namespace learning
} // namespace msime
