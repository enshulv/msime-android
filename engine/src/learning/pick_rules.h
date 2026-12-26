#pragma once

#include "learning/personal_counts.h"
#include "learning/selection.h"

#include <cstdint>
#include <optional>

namespace msime {
namespace learning {

constexpr int64_t kPieceWeight = 10000;
constexpr int64_t kPersonalStep = 2;

Policy policy_for(DictionaryKind kind, Policy pinyin, FrequencyMode japanese, FrequencyMode wubi);
std::optional<PickedWord> personal_word(InputScheme scheme, const UserDictionary &user, const Candidate &candidate);

} // namespace learning
} // namespace msime
