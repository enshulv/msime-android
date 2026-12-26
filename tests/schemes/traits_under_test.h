#pragma once

#include "msime/types/scheme_traits.h"
#include "schemes/scheme.h"

#include <array>

inline msime::SchemeTraits traits_under_test(msime::InputScheme scheme) {
    return msime::traits_of(scheme);
}

inline std::array<bool, 9> published(const msime::SchemeTraits &traits) {
    return {traits.mixes_english,     traits.mixes_local,     traits.grid_keys,
            traits.uppercase_literal, traits.number_modes,    traits.letter_modes,
            traits.lowercase_v,       traits.shuangpin_codes, traits.helpcode};
}
