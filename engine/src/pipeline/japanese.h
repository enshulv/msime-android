#pragma once

#include "pipeline/local_candidates.h"

#include <optional>

namespace msime {
namespace pipeline {

std::optional<LocalCandidates> find_japanese(const Query &query, const ModeSet &modes, Lookup &lookup, T9Index &t9);

} // namespace pipeline
} // namespace msime
