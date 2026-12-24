#pragma once

#include "msime/types/candidate.h"

#include <vector>

namespace msime {

struct CandidateGroup {
    std::vector<Candidate> candidates;
    double whole_bonus = 0;
    bool trim = false;
};

} // namespace msime
