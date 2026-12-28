#pragma once

#include "msime/lookup/lattice.h"

#include <optional>
#include <string>

namespace msime {

std::optional<Candidate> neighbouring_key_sentence(const std::string &input, const std::vector<Candidate> &listed,
                                                   const Dictionary &dict, const DecodeOptions &options);

} // namespace msime
