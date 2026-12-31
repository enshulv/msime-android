#pragma once

#include "lookup/grid_slip_lattice.h"
#include "msime/options.h"
#include "msime/types/grid_reading.h"
#include "msime/types/grid_row.h"
#include "msime/types/sentence_clock.h"

#include <optional>
#include <vector>

namespace msime {

class LanguageModel;

struct GridTouch {
    const GridReading &reading;
    const std::vector<KeyLanding> &landings;
};

std::optional<GridRow> mended_grid_row(const GridTouch &touch, const std::vector<GridRow> &rows,
                                       const SessionOptions &options, const Dictionary &dictionary,
                                       const LanguageModel *model, SentenceClock clock, GridSlipLattice &lattice);

} // namespace msime
