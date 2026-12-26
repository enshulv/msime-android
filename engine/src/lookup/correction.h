#pragma once

#include "msime/lookup/autocorrect.h"
#include "msime/lookup/lattice.h"

#include <string>
#include <vector>

namespace msime {

std::vector<Candidate> decode_corrections(const std::string &input, const Dictionary &dict, const UserDictionary &user,
                                          const DecodeOptions &options);

void mark_umlaut_spellings(std::vector<Candidate> &candidates, const std::string &input, const DecodeOptions &options);

} // namespace msime
