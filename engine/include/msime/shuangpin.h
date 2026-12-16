#pragma once

#include <string>
#include <string_view>
#include <unordered_map>
#include <vector>

namespace msime {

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

struct ShuangpinProfile {
    const char *name;
    const char *display_name;
    // initial (zh/ch/sh or single letter) -> key
    std::unordered_map<std::string, std::string> initials;
    // final -> key (several finals can share a key)
    std::unordered_map<std::string, std::string> finals;
    // complete zero-initial syllable -> two-key code (e.g. "a" -> "aa")
    std::unordered_map<std::string, std::string> zero_initials;
};

const ShuangpinProfile &shuangpin_profile(ShuangpinScheme scheme);
ShuangpinScheme shuangpin_scheme_from_name(std::string_view name);
const char *shuangpin_scheme_name(ShuangpinScheme scheme);
int shuangpin_scheme_count();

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
