#pragma once

#include "msime/types/candidate.h"
#include "msime/types/segment.h"

#include <vector>

namespace msime {

struct Conversion {
    std::vector<Candidate> candidates;
    std::vector<Segment> segments;
};

} // namespace msime
