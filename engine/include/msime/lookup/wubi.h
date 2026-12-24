#pragma once

#include "msime/resources/dictionary.h"
#include "msime/types/candidate.h"

#include <string>
#include <vector>

namespace msime {

std::vector<Candidate> decode_wubi(const std::string &code, const std::string &literal, const Dictionary &wubi);

} // namespace msime
