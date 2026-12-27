#pragma once

#include "msime/types/input.h"

#include <string>
#include <unordered_map>
#include <utility>
#include <vector>

namespace msime {

// Digit/group code for each letter a..z under the grid (index = letter - 'a').
const char *grid_keypad(KeyGrid grid);
// Group code of a letter under the grid (0 if not a code).
char grid_code_of(KeyGrid grid, char letter);
// Letters printed on a code key (e.g. '2' -> "abc", 'a' -> "as").
std::string grid_letters(KeyGrid grid, char code);
bool grid_is_code(KeyGrid grid, char code);
// Encodes a pinyin syllable/key into its group-code string.
std::string grid_encode(KeyGrid grid, const std::string &pinyin);

struct GridInput {
    std::string codes;
    std::string precise;

    bool allows(size_t position, char letter) const { return !precise[position] || precise[position] == letter; }
};

GridInput grid_input(KeyGrid grid, const std::string &keys, const std::string &typed);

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

} // namespace msime
