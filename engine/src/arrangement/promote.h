#pragma once

#include "msime/types/candidate.h"

#include <string>
#include <vector>

namespace msime {
namespace arrangement {

void promote(std::vector<Candidate> &candidates, const std::string &chosen, const std::vector<std::string> &pool);

} // namespace arrangement
} // namespace msime
