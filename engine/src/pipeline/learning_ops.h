#pragma once

#include "learning/selection.h"
#include "msime/options.h"
#include "pipeline/local_candidates.h"
#include "query/query.h"

#include <cstdint>
#include <string>
#include <vector>

namespace msime {
namespace pipeline {

int64_t seconds_of(const LocalDateTime &time);
learning::Shown offered(const std::vector<Candidate> &shown, const Composition &composition,
                        const LocalCandidates &local, const LocalDateTime &time);

// What one session teaches the user data: the words picked and the pieces still waiting to form one.
struct Learner {
    UserDictionary *user = nullptr;
    learning::Pieces pieces;

    void expire(int64_t now);
    void learn(const SessionOptions &options, const Resources &resources, const learning::Shown &shown, size_t index,
               bool by_character);
};

} // namespace pipeline
} // namespace msime
