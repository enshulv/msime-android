#pragma once

#include "msime/learning/user_dictionary.h"
#include "msime/types/japanese.h"

#include <cstddef>
#include <string>
#include <vector>

namespace msime {
namespace learning {

// The user's Japanese words and remembered ranks, laid over the dictionary order for the kana typed.
void arrange_japanese(std::vector<Candidate> &candidates, const UserDictionary &user, const JapaneseReading &reading);

// Moves a candidate among those consuming the same keys and returns the record that remembers it.
OrderRecord japanese_move(const UserDictionary &user, const std::vector<Candidate> &candidates, size_t index,
                          const std::string &kana, size_t to);

size_t japanese_place(const std::vector<Candidate> &candidates, size_t index);

} // namespace learning
} // namespace msime
