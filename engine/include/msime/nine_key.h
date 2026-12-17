#pragma once

#include "msime/lattice.h"

#include <cstdint>
#include <string>
#include <unordered_map>
#include <vector>

namespace msime {

enum class KeyGrid {
    NineKey = 0,     // 2-9 T9
    FourteenKey = 1, // q e t u o a d g j l z c b m
    EighteenKey = 2, // q w r y u i p a s f h j l z x v b m
};

// Digit/group code for each letter a..z under the grid (index = letter - 'a').
const char *grid_keypad(KeyGrid grid);
// Group code of a letter under the grid (0 if not a code).
char grid_code_of(KeyGrid grid, char letter);
// Letters printed on a code key (e.g. '2' -> "abc", 'a' -> "as").
std::string grid_letters(KeyGrid grid, char code);
bool grid_is_code(KeyGrid grid, char code);
// Encodes a pinyin syllable/key into its group-code string.
std::string grid_encode(KeyGrid grid, const std::string &pinyin);

struct SpellingPiece {
    std::string piece;
    bool complete = false;
};

// Precomputed spelling table for one grid: every prefix of every syllable
// grouped by its group code.
class SpellingTable {
  public:
    explicit SpellingTable(KeyGrid grid);
    KeyGrid grid() const { return grid_; }
    const std::vector<SpellingPiece> &pieces_for(const std::string &code) const;
    // Complete syllables matching the code prefix at the start of `code`
    // (longest coverage first).
    std::vector<std::string> spellings_for(const std::string &code, size_t limit = 24) const;
    const std::vector<std::pair<std::string, std::string>> &coded_syllables() const { return syllables_; }

  private:
    KeyGrid grid_;
    std::unordered_map<std::string, std::vector<SpellingPiece>> by_code_;
    std::vector<std::pair<std::string, std::string>> syllables_; // (syllable, code)
};

// Decodes a digit/group-code string into ranked candidates.
class NineKeyDecoder {
  public:
    explicit NineKeyDecoder(KeyGrid grid);

    // `digits` contains grid codes (digits for NineKey, group letters for
    // 14/18-key). `options.max_candidates` caps the result.
    std::vector<Candidate> decode(const std::string &digits, const Dictionary &dict, const Dictionary &english,
                                  const UserDictionary &user, const DecodeOptions &options) const;

    // Possible complete-syllable spellings covering the start of `digits`,
    // used for the left column of the nine-key keyboard.
    std::vector<std::string> spellings_for(const std::string &digits, size_t limit = 16) const;

    // English T9 candidates for a digit string.
    std::vector<Candidate> decode_english(const std::string &digits, const Dictionary &english,
                                          size_t limit = 8) const;

    KeyGrid grid() const { return grid_; }

  private:
    void ensure_english_index(const Dictionary &english) const;

    KeyGrid grid_;
    SpellingTable table_;
    std::unordered_map<std::string, std::vector<std::string>> syllables_by_code_;
    size_t max_code_length_ = 0;
    mutable const Dictionary *english_indexed_ = nullptr;
    mutable std::vector<std::pair<std::string, const WordItem *>> english_by_code_;
};

} // namespace msime
