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
    bool respaced = false;
};

void prepare_correction_tables();

bool correction_tables_prepared();

bool adjacent_keys(char first, char second);

bool is_intentional_spelling(const std::string &input);

constexpr int kMaxTypos = 3;

std::vector<CorrectedReading> correct_readings(const std::string &input, const CorrectionRules &rules,
                                               size_t limit = 24, int max_errors = kMaxTypos);

} // namespace msime
