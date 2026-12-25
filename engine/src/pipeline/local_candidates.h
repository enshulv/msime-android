#pragma once

#include "arrangement/externals.h"
#include "composition/composition.h"
#include "lookup/lookup.h"
#include "modes/mode.h"
#include "msime/resources/t9_index.h"
#include "msime/types/composition_reading.h"
#include "msime/types/helpcode_split.h"
#include "schemes/scheme.h"

#include <string>
#include <vector>

namespace msime {
namespace pipeline {

struct LocalCandidates {
    std::vector<Candidate> candidates;
    std::vector<Segment> segments;
    HelpcodeSplit helpcode;
    std::string pinyin;
    bool taken_by_mode = false;
};

LocalCandidates find_local(const Query &query, const ModeSet &modes, const Scheme &scheme, Lookup &lookup, T9Index &t9,
                           const HelpcodeSplit &previous);

std::vector<Candidate> present(const LocalCandidates &local, const arrangement::ExternalList &externals,
                               const Composition &composition, const Scheme &scheme, const SessionOptions &options);

std::string spelled_preedit(const std::vector<Candidate> &candidates, std::string preedit);
CompositionReading read_composition(const LocalCandidates &local, const Scheme &scheme, const SessionOptions &options,
                                    uint64_t version);

} // namespace pipeline
} // namespace msime
