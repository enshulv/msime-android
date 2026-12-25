#pragma once

#include "msime/types/key_stroke.h"
#include "msime/types/reading.h"

#include <string>

namespace msime {

// Dachen (大千) bopomofo keyboard layout, following libchewing's standard layout
// (same table as MSIME-Windows / msime zhuyin/layout.rs).
// Returns the bopomofo symbol for an ASCII key, or empty for non-symbol keys.
std::string dachen_symbol(char key);
// True for tone keys: space (tone 1), '6' (2), '3' (3), '4' (4), '7' (neutral).
bool dachen_is_tone_key(char key);

ZhuyinParse parse_dachen(const std::string &keys);

struct ZhuyinKeyState {
    bool composing = false;
    bool open = false;
    bool completed = false;
    bool has_list = false;
    bool list_open = false;
};

KeyPlan plan_zhuyin_key(const KeyStroke &stroke, const ZhuyinKeyState &state);

} // namespace msime
