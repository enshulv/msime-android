#pragma once

#include "msime/types/candidate.h"

#include <cstddef>

namespace msime {

enum class GridRowKind { Word, Sentence, Initials };

struct GridRow {
    Candidate candidate;
    GridRowKind kind = GridRowKind::Word;
    size_t covered = 0;
    size_t syllables = 1;
    bool complete = true;
    bool fuzzy = false;
    double mass = 0;
};

} // namespace msime
