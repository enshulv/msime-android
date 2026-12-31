#pragma once

#include "arrangement/externals.h"
#include "arrangement/mixed.h"
#include "composition/composition.h"
#include "lookup/lookup.h"
#include "modes/mode.h"
#include "msime/resources/t9_index.h"
#include "msime/types/composition_reading.h"
#include "msime/types/helpcode_split.h"
#include "schemes/scheme.h"

#include <optional>
#include <string>
#include <vector>

namespace msime {
namespace pipeline {

struct MixedInput {
    arrangement::MixedSources sources;
    arrangement::MixedContext context;
    Candidate fallback;
};

struct LocalCandidates {
    std::string reading_line;
    std::vector<GridChoice> choices;
    std::vector<Candidate> candidates;
    std::vector<Segment> segments;
    std::optional<MixedInput> mixed;
    HelpcodeSplit helpcode;
    const HelpcodeTable *syllable_table = nullptr;
    std::string pinyin;
    std::string kana;
    std::string grid_slot;
    bool taken_by_mode = false;
    SentenceChoices sentences;
    char mode = '\0';

    void forget() {
        candidates.clear();
        segments.clear();
        mixed.reset();
        reading_line.clear();
        choices.clear();
        sentences = {};
        grid_slot.clear();
    }
};

LocalCandidates find_local(const Query &query, const ModeSet &modes, const Scheme &scheme, Lookup &lookup, T9Index &t9,
                           const HelpcodeSplit &previous);

std::vector<Candidate> present(const LocalCandidates &local, const arrangement::ExternalList &externals,
                               const Composition &composition, const Scheme &scheme, const SessionOptions &options);

std::vector<Candidate> arranged(const MixedInput &mixed, arrangement::MixedSources sources);

std::string preedit(const LocalCandidates &local, const std::vector<Candidate> &shown, const ModeSet &modes,
                    const SchemeSet &schemes, const SessionOptions &options, const CompositionView &composition,
                    PreeditForm form);
std::string in_typed_case(std::string line, const LocalCandidates &local, const SessionOptions &options,
                          const CompositionView &composition);
CompositionReading read_composition(const LocalCandidates &local, const Scheme &scheme, const SessionOptions &options,
                                    uint64_t version);

std::string reading_key(const CompositionReading &reading, const std::string &raw);

} // namespace pipeline
} // namespace msime
