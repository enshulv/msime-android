#pragma once

#include "msime/types/input.h"
#include "msime/types/shuangpin_profile.h"

#include <set>
#include <string>
#include <string_view>
#include <vector>

namespace msime {

const ShuangpinProfile &shuangpin_profile(ShuangpinScheme scheme);
ShuangpinScheme shuangpin_scheme_from_name(std::string_view name);
const char *shuangpin_scheme_name(ShuangpinScheme scheme);
int shuangpin_scheme_count();

const std::set<std::string> &shuangpin_syllable_set();

std::string shuangpin_initial_of(const ShuangpinProfile &profile, char key);
std::vector<std::string> shuangpin_zero_initials_on(const ShuangpinProfile &profile, char key);

// Decode one two-key syllable code into every legal syllable it may stand for.
std::vector<std::string> shuangpin_decode_pair(const ShuangpinProfile &profile, std::string_view pair);

// Encode one complete syllable into its two-key code (empty if unknown).
std::string shuangpin_encode_syllable(const ShuangpinProfile &profile, const std::string &syllable);

// Decode a whole shuangpin input string into all syllable sequences for the
// complete pairs, plus the raw trailing partial key (empty when input length
// is even). `codes` in the result is the original input string.
struct ShuangpinDecode {
    std::vector<std::vector<std::string>> readings;
    std::string partial_key;
    bool complete = false;
};
ShuangpinDecode shuangpin_decode(const ShuangpinProfile &profile, const std::string &input);

} // namespace msime
