#pragma once

#include "msime/syllables.h"

#include <string>
#include <vector>

namespace msime {

struct CorrectionRules {
    bool transposition = false;
    bool neighbor = false;
    bool deletion = false;
    bool insertion = false;

    bool any() const { return transposition || neighbor || deletion || insertion; }
};

struct CorrectedReading {
    Segments syllables;
    std::vector<int> offsets;
    int errors = 0;
    int cost = 0;
};

bool is_intentional_spelling(const std::string &input);

std::vector<CorrectedReading> correct_readings(const std::string &input, const CorrectionRules &rules,
                                               size_t limit = 24);

} // namespace msime
