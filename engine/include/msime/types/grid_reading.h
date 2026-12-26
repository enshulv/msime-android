#pragma once

#include <cstddef>
#include <string>
#include <vector>

namespace msime {

struct GridPath {
    std::vector<std::string> syllables;
    bool tail_complete = true;

    size_t covered() const {
        size_t letters = 0;
        for (const auto &syllable : syllables) letters += syllable.size();
        return letters;
    }
};

struct ReadingLock {
    size_t start = 0;
    std::string syllable;
    std::string padding;
    std::vector<size_t> removed_cuts;
    char initial = 0;
    bool undoable = true;
};

struct GridHelpcode {
    bool open = false;
    std::string keys;
    std::string picked;
};

struct GridState {
    std::vector<ReadingLock> locks;
    char initial = 0;
    size_t initial_length = 0;
    GridHelpcode helpcode;
    bool single_only = false;
    std::string strokes;
};

enum class GridChoiceKind { Syllable, Letter, Digit, Helpcode };

struct GridChoice {
    GridChoiceKind kind = GridChoiceKind::Syllable;
    std::string text;
    size_t start = 0;
    std::string padding;
    bool replaces_last = false;
};

struct GridReading {
    std::string codes;
    std::string precise;
    std::string typed_codes;
    std::string typed_precise;
    std::vector<size_t> cuts;
    std::vector<size_t> consumed_raw;
    std::vector<GridPath> paths;
    std::vector<std::string> heads;
    std::vector<std::string> locked;
    char initial = 0;
    bool spelled_only = false;
    bool single_only = false;
    bool filtering = false;
    bool whole_only = false;
    std::string strokes;
    std::vector<std::string> helpcode;
};

} // namespace msime
