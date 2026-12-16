#pragma once

#include "msime/lattice.h"

#include <string>
#include <vector>

namespace msime {

// Dachen (大千) bopomofo keyboard layout, following libchewing's standard layout
// (same table as MSIME-Windows / msime zhuyin/layout.rs).
// Returns the bopomofo symbol for an ASCII key, or empty for non-symbol keys.
std::string dachen_symbol(char key);
// True for tone keys: space (tone 1), '6' (2), '3' (3), '4' (4), '7' (neutral).
bool dachen_is_tone_key(char key);

struct ZhuyinSyllable {
    std::string text;   // bopomofo syllable, tone mark appended when present
    int raw_len = 0;    // number of ASCII keys consumed (tone key included)
    bool has_tone = false;
};

struct ZhuyinParse {
    std::vector<ZhuyinSyllable> syllables; // completed syllables
    std::string open;                      // unfinished trailing syllable (bopomofo)
    int open_raw_len = 0;
    // Display form: completed syllables + open syllable joined without spaces.
    std::string display() const;
};

ZhuyinParse parse_dachen(const std::string &keys);

// Decode a Dachen key sequence against the zhuyin dictionary (keys are
// space-separated bopomofo syllables, tone 1 unmarked).
std::vector<Candidate> decode_zhuyin(const std::string &keys, const Dictionary &dict, const UserDictionary &user,
                                     const DecodeOptions &options);

} // namespace msime
