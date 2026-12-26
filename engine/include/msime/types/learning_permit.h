#pragma once

#include <optional>

namespace msime {

class LearningPermit {
  public:
    static std::optional<LearningPermit> when(bool learning_enabled) {
        if (!learning_enabled) return std::nullopt;
        return LearningPermit();
    }

  private:
    LearningPermit() = default;
};

} // namespace msime
