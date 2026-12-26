#pragma once

#include "lookup/lookup.h"
#include "msime/types/composition_reading.h"

#include <string>
#include <vector>

namespace msime {
namespace pipeline {

void finish_english(const Query &query, Lookup &lookup, std::vector<Candidate> &candidates);
void finish_temporary_english(const std::string &typed, std::vector<Candidate> &candidates);
void learn_entered(UserDictionary *user, const SessionOptions &options, const Dictionary *english,
                   const CompositionReading &reading, const std::string &typed, const std::string &committed,
                   int64_t now);

} // namespace pipeline
} // namespace msime
