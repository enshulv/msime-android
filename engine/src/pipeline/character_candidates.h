#pragma once

#include "msime/types/candidate.h"
#include "pipeline/local_candidates.h"
#include "query/query.h"
#include "schemes/scheme.h"

#include <string>
#include <vector>

namespace msime {
namespace pipeline {

struct CharacterSlot {
    std::vector<std::string> syllables;
    int consumed = 0;
    bool empty() const { return syllables.empty(); }
};

CharacterSlot character_slot(const LocalCandidates &local, const Query &query, const Scheme &scheme,
                             const std::string &spelled_line);
void append_characters(std::vector<Candidate> &shown, const CharacterSlot &slot, const Query &query,
                       const Dictionary &dictionary);
std::vector<Candidate> character_candidates(const CharacterSlot &slot, const Query &query,
                                            const Dictionary &dictionary);

} // namespace pipeline
} // namespace msime
