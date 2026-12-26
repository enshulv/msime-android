#pragma once

#include <type_traits>

namespace msime {

template <class Found> const auto &word_of(const Found &found) {
    if constexpr (std::is_pointer_v<Found>) {
        return *found;
    } else {
        return found;
    }
}

} // namespace msime
