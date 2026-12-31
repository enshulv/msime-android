#pragma once

#include "msime/learning/user_dictionary.h"
#include "msime/options.h"
#include "msime/resources/dictionary.h"
#include "msime/syllables.h"
#include "msime/types/grid_reading.h"
#include "msime/types/grid_row.h"
#include "msime/types/sentence_clock.h"

#include <vector>

namespace msime {

class LanguageModel;

std::vector<GridRow> grid_rows(const GridReading &reading, const SessionOptions &options, const Dictionary &dictionary,
                               const LanguageModel *model = nullptr, const UserDictionary *personal = nullptr,
                               SentenceClock clock = &std::chrono::steady_clock::now);

std::vector<LooseCut> whole_grid_cuts(const GridReading &reading, const SessionOptions &options);

} // namespace msime
