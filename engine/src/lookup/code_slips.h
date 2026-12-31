#pragma once

#include "lookup/code_slip_lattice.h"
#include "msime/options.h"
#include "msime/types/candidate.h"
#include "msime/types/grid_reading.h"
#include "msime/types/grid_row.h"
#include "msime/types/reading.h"
#include "msime/types/sentence_clock.h"

#include <memory>
#include <optional>
#include <string>
#include <vector>

namespace msime {

class LanguageModel;

struct GridTouch {
    const GridReading &reading;
    const std::vector<KeyLanding> &landings;
};

std::optional<GridRow> mended_grid_row(const GridTouch &touch, const std::vector<GridRow> &rows,
                                       const SessionOptions &options, const Dictionary &dictionary,
                                       const LanguageModel *model, SentenceClock clock, CodeSlipLattice &lattice);

struct PairTouch {
    const std::string &keys;
    const std::vector<KeyLanding> &landings;
    const std::vector<Candidate> &found;
    const std::vector<SpelledKeys> &spelled;
};

std::optional<Candidate> mended_pair_candidate(const PairTouch &touch, std::shared_ptr<const CodeBook> book,
                                               const SessionOptions &options, const Dictionary &dictionary,
                                               const LanguageModel *model, SentenceClock clock,
                                               CodeSlipLattice &lattice);

} // namespace msime
