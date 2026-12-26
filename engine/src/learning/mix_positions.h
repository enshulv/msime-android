#pragma once

#include "msime/types/input.h"

#include <optional>

namespace msime {
namespace learning {

using msime::FrequencyMode;

struct PositionRules {
    FrequencyMode mode = FrequencyMode::Promote;
    int linear_step = 1;
    int page_size = 6;
};

enum class EnglishPick { Itself, Earlier, Later, Other };

std::optional<int> target_rank(FrequencyMode mode, int rank, int linear_step);
std::optional<int> english_position_after(const PositionRules &rules, int english_rank, EnglishPick pick,
                                          int picked_rank);
std::optional<int> phrase_step_after_word(const PositionRules &rules, int step, int word_rank);
std::optional<int> phrase_step_after_phrase(const PositionRules &rules, int step);

} // namespace learning
} // namespace msime
