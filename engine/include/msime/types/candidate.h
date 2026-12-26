#pragma once

#include <cstdint>
#include <string>

namespace msime {

// Candidate sources (string ids are used by the Android UI to pick icons/labels).
namespace source {
constexpr const char *kQuanpin = "quanpin";
constexpr const char *kWubi = "wubi";
constexpr const char *kJianpin = "jianpin";
constexpr const char *kFuzzy = "fuzzy";
constexpr const char *kSentence = "sentence";
constexpr const char *kPrefix = "prefix";
constexpr const char *kUser = "user";
constexpr const char *kEnglish = "english";
constexpr const char *kEnglishCorrection = "english_correction";
constexpr const char *kCompletion = "completion";
constexpr const char *kRaw = "raw";
constexpr const char *kNineKey = "ninekey";
constexpr const char *kSymbol = "symbol";
constexpr const char *kEmoji = "emoji";
constexpr const char *kKaomoji = "kaomoji";
constexpr const char *kDateTime = "datetime";
constexpr const char *kQuickPhrase = "phrase";
constexpr const char *kVMode = "vmode";
constexpr const char *kJapanese = "japanese";
constexpr const char *kRadical = "radical";
constexpr const char *kSuperJianpin = "superjianpin";
constexpr const char *kConversion = "conversion";
constexpr const char *kCorrection = "correction";
constexpr const char *kLatin = "latin";
} // namespace source

enum class HanEdge { First, Last };

struct Candidate {
    std::string text;
    std::string key;        // canonical pinyin key used for learning
    std::string source;     // one of source::*
    std::string annotation; // optional secondary display (e.g. pinyin)
    double score = 0;
    int consumed_raw = 0; // raw input units consumed when selected
    bool whole = true;    // covers the complete raw input
    int32_t weight = 0;
    bool is_user = false;
    bool marked = false;
    std::string word{};
    std::string spelling{};
    int fixed_position = 0;
};

} // namespace msime
