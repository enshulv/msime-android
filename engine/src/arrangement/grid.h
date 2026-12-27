#pragma once

#include "msime/types/grid_reading.h"
#include "msime/types/grid_row.h"
#include "msime/types/offer.h"
#include "query/query.h"

#include <array>
#include <vector>

namespace msime {
namespace arrangement {

struct GridEnglish {
    std::vector<Offer> offers;
    int32_t common_weight = 1;
};

struct GridDates {
    std::string word;
    std::vector<Offer> offers;
    bool expandable = false;
};

struct GridMixed {
    std::vector<GridDates> dates;
    std::array<std::vector<Offer>, kBlendCount> offers;
    std::vector<Offer> phrase_completions;
    int phrase_step = 0;
};

void place_remembered(std::vector<Candidate> &candidates, const UserDictionary &user, const std::string &slot);
std::vector<Candidate> mix_grid(std::vector<Candidate> candidates, const GridMixed &mixed, int consumed);
std::vector<Candidate> arrange_grid(std::vector<GridRow> rows, const GridEnglish &english, const Query &query,
                                    const GridReading &reading);

} // namespace arrangement
} // namespace msime
