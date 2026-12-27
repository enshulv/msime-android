#include "msime/resources/grid.h"

#include "msime/syllables.h"
#include "msime/utf8.h"

#include <algorithm>
#include <unordered_set>

namespace msime {

namespace {

constexpr const char *kNineKeypad = "22233344455566677778889999";
constexpr const char *kFourteenKeypad = "abcdedggujjlmbooqeatucqztz";
constexpr const char *kEighteenKeypad = "abxswffhijjlmbipqrsruvwxyz";
constexpr const char *kNineKeyGroups[10] = {"", "", "abc", "def", "ghi", "jkl", "mno", "pqrs", "tuv", "wxyz"};
constexpr const char *kFourteenKeyGroups[] = {"qw", "er", "ty", "ui", "op", "as", "df",
                                              "gh", "jk", "l",  "zx", "cv", "bn", "m"};
constexpr const char *kEighteenKeyGroups[] = {"q",  "we", "rt", "y", "u", "io", "p", "a",  "sd",
                                              "fg", "h",  "jk", "l", "z", "xc", "v", "bn", "m"};

} // namespace

const char *grid_keypad(KeyGrid grid) {
    switch (grid) {
    case KeyGrid::NineKey: return kNineKeypad;
    case KeyGrid::FourteenKey: return kFourteenKeypad;
    case KeyGrid::EighteenKey: return kEighteenKeypad;
    }
    return kNineKeypad;
}

char grid_code_of(KeyGrid grid, char letter) {
    if (letter >= 'A' && letter <= 'Z') letter = static_cast<char>(letter - 'A' + 'a');
    if (letter < 'a' || letter > 'z') return 0;
    return grid_keypad(grid)[letter - 'a'];
}

std::string grid_letters(KeyGrid grid, char code) {
    switch (grid) {
    case KeyGrid::NineKey:
        if (code >= '0' && code <= '9') return kNineKeyGroups[code - '0'];
        return {};
    case KeyGrid::FourteenKey:
        for (const char *group : kFourteenKeyGroups) {
            if (group[0] == code) return group;
        }
        return {};
    case KeyGrid::EighteenKey:
        for (const char *group : kEighteenKeyGroups) {
            if (group[0] == code) return group;
        }
        return {};
    }
    return {};
}

bool grid_is_code(KeyGrid grid, char code) {
    if (grid == KeyGrid::NineKey) return code >= '2' && code <= '9';
    return !grid_letters(grid, code).empty();
}

std::string grid_encode(KeyGrid grid, const std::string &pinyin) {
    std::string out;
    out.reserve(pinyin.size());
    for (char ch : pinyin) {
        if (ch >= 'a' && ch <= 'z') {
            out.push_back(grid_code_of(grid, ch));
        }
    }
    return out;
}

GridInput grid_input(KeyGrid grid, const std::string &keys, const std::string &typed) {
    GridInput input{keys, std::string(keys.size(), '\0')};
    for (size_t i = 0; i < keys.size() && i < typed.size(); ++i) {
        if (typed[i] < 'A' || typed[i] > 'Z') continue;
        input.codes[i] = grid_code_of(grid, keys[i]);
        input.precise[i] = keys[i];
    }
    return input;
}

SpellingTable::SpellingTable(KeyGrid grid) : grid_(grid) {
    std::unordered_set<std::string> seen;
    for (const auto &syllable : intact_syllables()) {
        for (size_t end = 1; end <= syllable.size(); ++end) {
            std::string prefix = syllable.substr(0, end);
            if (!seen.insert(prefix).second) continue;
            std::string code = grid_encode(grid, prefix);
            by_code_[code].push_back(SpellingPiece{prefix, prefix == syllable});
        }
        syllables_.emplace_back(syllable, grid_encode(grid, syllable));
    }
    // Sort each code bucket: complete pieces first, then longer pieces, then lexicographic.
    for (auto &entry : by_code_) {
        std::sort(entry.second.begin(), entry.second.end(), [](const SpellingPiece &a, const SpellingPiece &b) {
            if (a.complete != b.complete) return a.complete > b.complete;
            if (a.piece.size() != b.piece.size()) return a.piece.size() > b.piece.size();
            return a.piece < b.piece;
        });
    }
}

const std::vector<SpellingPiece> &SpellingTable::pieces_for(const std::string &code) const {
    static const std::vector<SpellingPiece> empty;
    auto found = by_code_.find(code);
    return found == by_code_.end() ? empty : found->second;
}

std::vector<std::string> SpellingTable::spellings_for(const std::string &code, size_t limit) const {
    std::vector<std::string> result;
    if (code.empty()) return result;
    // Complete syllables whose code matches the start of `code` (the user is
    // partway through typing the syllable) or that complete the whole run.
    for (const auto &entry : syllables_) {
        const auto &syllable = entry.first;
        const auto &syllable_code = entry.second;
        bool matches = starts_with(code, syllable_code) || starts_with(syllable_code, code);
        if (!matches) continue;
        result.push_back(syllable);
    }
    std::sort(result.begin(), result.end(), [&](const std::string &a, const std::string &b) {
        const std::string ca = grid_encode(grid_, a), cb = grid_encode(grid_, b);
        size_t covered_a = std::min(ca.size(), code.size());
        size_t covered_b = std::min(cb.size(), code.size());
        if (covered_a != covered_b) return covered_a > covered_b;
        return a < b;
    });
    if (result.size() > limit) result.resize(limit);
    return result;
}

} // namespace msime
