#pragma once

#include "msime/dictionary.h"
#include "msime/user_dictionary.h"

#include <cstdint>
#include <string>
#include <vector>

namespace msime {

// Candidate sources (string ids are used by the Android UI to pick icons/labels).
namespace source {
constexpr const char *kQuanpin = "quanpin";
constexpr const char *kJianpin = "jianpin";
constexpr const char *kFuzzy = "fuzzy";
constexpr const char *kSentence = "sentence";
constexpr const char *kPrefix = "prefix";
constexpr const char *kUser = "user";
constexpr const char *kEnglish = "english";
constexpr const char *kCompletion = "completion";
constexpr const char *kRaw = "raw";
constexpr const char *kNineKey = "ninekey";
constexpr const char *kSymbol = "symbol";
constexpr const char *kEmoji = "emoji";
constexpr const char *kKaomoji = "kaomoji";
constexpr const char *kDateTime = "datetime";
constexpr const char *kQuickPhrase = "phrase";
constexpr const char *kVMode = "vmode";
} // namespace source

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
};

struct DecodeOptions {
    uint32_t fuzzy_rules = 0;
    bool jianpin_enabled = true;
    bool sentence_enabled = true;
    bool prefix_completion_enabled = true;
    bool english_enabled = true;
    bool nine_key_english = true;
    bool allow_partial = true;
    size_t max_candidates = 80;
};

// Decode full-pinyin input into ranked candidates. `input` is lowercased ASCII
// letters with optional apostrophes used as manual syllable boundaries.
std::vector<Candidate> decode_quanpin(const std::string &input, const Dictionary &dict, const Dictionary &english,
                                      const UserDictionary &user, const DecodeOptions &options);

// Decode a list of pinyin readings (used by shuangpin). `raw_units` is the
// number of raw input units each syllable consumes (2 for shuangpin, 1 for
// quanpin); `partial_tail` is an unfinished trailing key (may be empty).
std::vector<Candidate> decode_readings(const std::vector<std::vector<std::string>> &readings,
                                       const std::string &partial_tail, int units_per_syllable,
                                       const Dictionary &dict, const Dictionary &english,
                                       const UserDictionary &user, const DecodeOptions &options);

// Merge and rank candidate lists: sorts by score (whole candidates first),
// dedupes by text (keeping the highest scored / whole variant).
void rank_candidates(std::vector<Candidate> &candidates, size_t limit);

} // namespace msime
