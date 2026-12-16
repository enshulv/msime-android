#pragma once

#include <string>

namespace msime {

struct RomajiResult {
    std::string kana;    // converted hiragana
    std::string pending; // trailing romaji that is still an unfinished syllable
};

// Converts romaji to hiragana (greedy longest match, handles digraphs, small
// tsu from doubled consonants, and syllable-final n / n').
RomajiResult romaji_to_hiragana(const std::string &input);

// Hiragana -> Katakana (Unicode shift).
std::string hiragana_to_katakana(const std::string &hiragana);

} // namespace msime
