#pragma once

#include <array>
#include <cstddef>
#include <cstdint>

namespace msime {

inline constexpr uint8_t kAsLikelyAsTyped = 100;
inline constexpr size_t kLandingKeys = 3;

struct KeyLanding {
    std::array<char, kLandingKeys> near{};
    std::array<uint8_t, kLandingKeys> odds{};

    bool empty() const { return !near.front(); }

    void add(char key, uint8_t likelihood) {
        for (size_t i = 0; i < kLandingKeys; ++i) {
            if (near[i]) continue;
            near[i] = key;
            odds[i] = likelihood;
            return;
        }
    }
};

} // namespace msime
