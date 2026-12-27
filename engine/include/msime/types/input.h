#pragma once

#include "msime/types/bridge_enums.h"

namespace msime {

enum class OptionEffect {
    None = 0,
    Requery = 1,
    Clear = 2,
};

enum class InputMode {
    Chinese = 0,
    English = 1,
    Japanese = 2,
};

enum class FrequencyMode {
    Disabled = 0,
    Pin = 1,
    Halve = 2,
    Linear = 3,
    Promote = 4,
};

using WubiFrequencyMode = FrequencyMode;
using JapaneseFrequencyMode = FrequencyMode;

enum class ShuangpinScheme {
    Xiaohe = 0,
    Ziranma,
    Shoudao,
    Microsoft,
    Sogou,
    Ziguang,
    ZhinengAbc,
    Guobiao,
    Jiajia,
};

enum class WubiZMode {
    Off = 0,
    Wildcard = 1,
};

enum class JapaneseSchema {
    Romaji = 0,
    JisKana = 1,
};

enum class JapanesePreeditStyle {
    Raw = 0,
    Segmented = 1,
    Kana = 2,
};

enum class EditUnit { Letter, Kana };

enum class KeyGrid {
    NineKey = 0,     // 2-9 T9
    FourteenKey = 1, // q e t u o a d g j l z c b m
    EighteenKey = 2, // q w r y u i p a s f h j l z x v b m
};

enum class PunctuationLock {
    Follow = 0,
    Chinese = 1,
    English = 2,
};

inline bool opens_as_written(bool uppercase_literal, InputMode mode, char first) {
    return uppercase_literal && mode == InputMode::Chinese && first >= 'A' && first <= 'Z';
}

} // namespace msime
