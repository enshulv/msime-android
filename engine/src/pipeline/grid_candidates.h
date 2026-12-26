#pragma once

#include "pipeline/local_candidates.h"

namespace msime {
namespace pipeline {

void find_grid(const Query &query, const Scheme &scheme, const Reading &reading, Lookup &lookup, T9Index &t9,
               LocalCandidates &local);

} // namespace pipeline
} // namespace msime
