#pragma once

#include "msime/types/shuangpin_profile.h"

#include <string>
#include <string_view>
#include <vector>

namespace msime {

enum class LayoutErrorCode {
    FileTooLarge = 1,
    Syntax = 2,
    ZeroInitialClash = 3,
    SyllableUnreadable = 4,
    SyllableMisread = 5,
    MoreSyllablesWrong = 6,
    UnknownTable = 7,
    UnknownField = 8,
    UnknownInitial = 9,
    UnknownFinal = 10,
    UnknownZeroInitial = 11,
    InitialMissing = 12,
    InitialNotALetter = 13,
    InitialClash = 14,
    FinalsMissing = 15,
    FinalBadKey = 16,
    ZeroRuleMissing = 17,
    ZeroRuleBad = 18,
    ZeroCodeLength = 19,
};

struct LayoutError {
    LayoutErrorCode code;
    std::vector<std::string> args;
};

struct ShuangpinLayout {
    ShuangpinProfile profile;
    std::vector<LayoutError> errors;
};

std::string layout_error_line(const LayoutError &error);

ShuangpinLayout parse_shuangpin_layout(const std::string &id, std::string_view text);
std::string shuangpin_layout_text(const ShuangpinProfile &profile);
std::string shuangpin_context_keys(const ShuangpinProfile &profile, std::string_view context);

} // namespace msime
