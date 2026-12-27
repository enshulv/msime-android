#include "learning/mix_positions.h"

#include <algorithm>

namespace msime {
namespace learning {

namespace {

constexpr int kPromoteCeiling = 4;

} // namespace

std::optional<int> target_rank(FrequencyMode mode, int rank, int linear_step) {
    switch (mode) {
    case FrequencyMode::Disabled: return std::nullopt;
    case FrequencyMode::Pin: return 0;
    case FrequencyMode::Halve: return rank / 2;
    case FrequencyMode::Linear: return std::max(rank - linear_step, 0);
    case FrequencyMode::Promote: return rank > kPromoteCeiling ? kPromoteCeiling : std::max(rank - 1, 0);
    }
    return std::nullopt;
}

std::optional<int> english_position_after(const PositionRules &rules, int english_rank, EnglishPick pick,
                                          int picked_rank) {
    if (pick == EnglishPick::Itself) {
        if (english_rank <= 0) return std::nullopt;
        return target_rank(rules.mode, english_rank, rules.linear_step);
    }
    if (pick != EnglishPick::Later) return std::nullopt;
    const auto target = target_rank(rules.mode, picked_rank, rules.linear_step);
    if (!target || *target > english_rank) return std::nullopt;
    return std::min(english_rank + 1, rules.page_size - 1);
}

std::optional<int> phrase_step_after_word(const PositionRules &rules, int step, int word_rank) {
    if (word_rank < step) return std::nullopt;
    const auto target = target_rank(rules.mode, word_rank + 1, rules.linear_step);
    if (!target || *target > step) return std::nullopt;
    return std::min(step + 1, rules.page_size - 1);
}

std::optional<int> phrase_step_after_phrase(const PositionRules &rules, int step) {
    if (step <= 0) return std::nullopt;
    return target_rank(rules.mode, step, rules.linear_step);
}

} // namespace learning
} // namespace msime
