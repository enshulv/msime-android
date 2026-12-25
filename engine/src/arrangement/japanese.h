#pragma once

#include "msime/types/candidate.h"
#include "msime/types/japanese.h"

#include <vector>

namespace msime {
namespace arrangement {

std::vector<Candidate> order_japanese(const JapaneseMatches &matches, const JapaneseReading &reading);

} // namespace arrangement
} // namespace msime
