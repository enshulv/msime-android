#pragma once

#include <string>

namespace msime {

enum class KeyKind {
    Char,
    Space,
    Enter,
    Backspace,
    Escape,
    Tab,
    Up,
    Down,
    Left,
    Right,
    Home,
    End,
    Delete,
    Insert,
    PageUp,
    PageDown,
    Numpad,
    Other,
};

struct KeyStroke {
    KeyKind kind = KeyKind::Other;
    char ch = 0;
    bool shift = false;
    bool ctrl = false;
    bool alt = false;
    bool caps_lock = false;
};

enum class KeyOutcome {
    Pass,
    Handled,
    OpenList,
    CloseList,
    SelectHighlighted,
    SelectOnPage,
    HighlightPrevious,
    HighlightNext,
    PreviousPage,
    NextPage,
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
