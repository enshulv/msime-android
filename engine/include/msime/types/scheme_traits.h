#pragma once

#include "msime/types/input.h"

namespace msime {

template <class Tag> struct Capability {
    explicit constexpr Capability(bool value) : on(value) {}
    bool on;
};

using MixesEnglish = Capability<struct MixesEnglishTag>;
using MixesLocal = Capability<struct MixesLocalTag>;
using GridKeys = Capability<struct GridKeysTag>;
using UppercaseLiteral = Capability<struct UppercaseLiteralTag>;
using NumberModes = Capability<struct NumberModesTag>;
using LetterModes = Capability<struct LetterModesTag>;
using LowercaseV = Capability<struct LowercaseVTag>;
using ShuangpinCodes = Capability<struct ShuangpinCodesTag>;
using HelpKeys = Capability<struct HelpKeysTag>;
using SpellsPinyin = Capability<struct SpellsPinyinTag>;
using FullPinyin = Capability<struct FullPinyinTag>;
using SpellsZhuyin = Capability<struct SpellsZhuyinTag>;
using KeepsLetters = Capability<struct KeepsLettersTag>;
using LoadsCodeTable = Capability<struct LoadsCodeTableTag>;

struct SchemeTraits {
    constexpr SchemeTraits(MixesEnglish english, MixesLocal local, GridKeys grid, UppercaseLiteral uppercase,
                           NumberModes numbers, LetterModes letters, LowercaseV lower_v, ShuangpinCodes shuangpin,
                           HelpKeys codes, SpellsPinyin pinyin, FullPinyin full, SpellsZhuyin zhuyin, KeepsLetters kept,
                           LoadsCodeTable table)
        : mixes_english(english.on), mixes_local(local.on), grid_keys(grid.on), uppercase_literal(uppercase.on),
          number_modes(numbers.on), letter_modes(letters.on), lowercase_v(lower_v.on), shuangpin_codes(shuangpin.on),
          helpcode(codes.on), spells_pinyin(pinyin.on), full_pinyin(full.on), spells_zhuyin(zhuyin.on),
          keeps_letters(kept.on), loads_code_table(table.on) {}

    bool mixes_english;
    bool mixes_local;
    bool grid_keys;
    bool uppercase_literal;
    bool number_modes;
    bool letter_modes;
    bool lowercase_v;
    bool shuangpin_codes;
    bool helpcode;
    bool spells_pinyin;
    bool full_pinyin;
    bool spells_zhuyin;
    bool keeps_letters;
    bool loads_code_table;
};

constexpr bool types_pinyin_letters(const SchemeTraits &traits) {
    return traits.spells_pinyin && !traits.grid_keys;
}

constexpr SchemeTraits traits_of(InputScheme scheme) {
    switch (scheme) {
    case InputScheme::Quanpin:
        return {MixesEnglish{true}, MixesLocal{true},     GridKeys{false},  UppercaseLiteral{true},
                NumberModes{true},  LetterModes{true},    LowercaseV{true}, ShuangpinCodes{false},
                HelpKeys{true},     SpellsPinyin{true},   FullPinyin{true}, SpellsZhuyin{false},
                KeepsLetters{true}, LoadsCodeTable{false}};
    case InputScheme::Shuangpin:
        return {MixesEnglish{true}, MixesLocal{true},     GridKeys{false},   UppercaseLiteral{true},
                NumberModes{true},  LetterModes{true},    LowercaseV{false}, ShuangpinCodes{true},
                HelpKeys{true},     SpellsPinyin{true},   FullPinyin{false}, SpellsZhuyin{false},
                KeepsLetters{true}, LoadsCodeTable{false}};
    case InputScheme::NineKey:
        return {MixesEnglish{false}, MixesLocal{false},    GridKeys{true},    UppercaseLiteral{false},
                NumberModes{true},   LetterModes{true},    LowercaseV{false}, ShuangpinCodes{false},
                HelpKeys{false},     SpellsPinyin{true},   FullPinyin{false}, SpellsZhuyin{false},
                KeepsLetters{false}, LoadsCodeTable{false}};
    case InputScheme::Wubi:
        return {MixesEnglish{false}, MixesLocal{false},   GridKeys{false},   UppercaseLiteral{false},
                NumberModes{true},   LetterModes{false},  LowercaseV{false}, ShuangpinCodes{false},
                HelpKeys{false},     SpellsPinyin{false}, FullPinyin{false}, SpellsZhuyin{false},
                KeepsLetters{true},  LoadsCodeTable{true}};
    case InputScheme::Zhuyin:
        return {MixesEnglish{false}, MixesLocal{false},    GridKeys{false},   UppercaseLiteral{true},
                NumberModes{false},  LetterModes{false},   LowercaseV{false}, ShuangpinCodes{false},
                HelpKeys{false},     SpellsPinyin{false},  FullPinyin{false}, SpellsZhuyin{true},
                KeepsLetters{false}, LoadsCodeTable{false}};
    }
    return traits_of(InputScheme::NineKey);
}

} // namespace msime
