#pragma once

#include "learning/mix_positions.h"
#include "learning/selection.h"
#include "msime/types/learning_permit.h"

#include <cstddef>
#include <optional>
#include <string>

namespace msime {
namespace learning {

struct MixLearning {
    PositionRules rules;
    int trigger_count = 1;
    bool phrases = true;
};

std::optional<int> english_position_of(const UserDictionary &user, const std::string &input);
std::optional<SlotRecord> forgotten_english_position(const UserDictionary &user, const std::string &input);
int phrase_step_of(const UserDictionary &user, const std::string &code);
void learn_positions(const LearningPermit &permit, UserDictionary &user, const Shown &shown, size_t index,
                     const MixLearning &learning);

} // namespace learning
} // namespace msime
