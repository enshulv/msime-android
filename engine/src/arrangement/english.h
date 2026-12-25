#pragma once

#include "msime/types/candidate.h"

#include <string>
#include <vector>

namespace msime {
namespace arrangement {

void arrange_english(std::vector<Candidate> &candidates, const std::string &typed);
void arrange_corrections(std::vector<Candidate> &candidates, const std::string &typed, bool marked = true);

} // namespace arrangement
} // namespace msime
