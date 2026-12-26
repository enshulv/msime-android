#pragma once

#include "msime/types/bridge_enums.h"

#include <string>

namespace msime {

struct KeyStroke {
    KeyKind kind = KeyKind::Other;
    char ch = 0;
    bool shift = false;
    bool ctrl = false;
    bool alt = false;
    bool caps_lock = false;
};

struct KeyPlan {
    KeyOutcome outcome = KeyOutcome::Pass;
    int ordinal = 0;
    bool commit = false;
    bool erase = false;
    bool clear = false;
    char type = 0;
    std::string text;
};

} // namespace msime
