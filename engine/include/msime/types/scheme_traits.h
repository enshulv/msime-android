#pragma once

namespace msime {

struct SchemeTraits {
    bool mixes_english = false;
    bool mixes_local = false;
    bool grid_english = false;
    bool uppercase_literal = false;
    bool number_modes = false;
    bool letter_modes = false;
    bool lowercase_v = false;
    bool shuangpin_codes = false;
    bool helpcode = false;
};

} // namespace msime
