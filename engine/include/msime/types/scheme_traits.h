#pragma once

namespace msime {

struct SchemeTraits {
    bool mixes_english = false;
    bool mixes_local = false;
    bool grid_english = false;
    bool uppercase_literal = false;
    bool v_mode = false;
    bool v_mode_keys = false;
    bool helpcode = false;
    bool v_mode_uppercase = false;
};

} // namespace msime
