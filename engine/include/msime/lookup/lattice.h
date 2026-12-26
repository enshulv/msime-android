#pragma once

#include "msime/learning/user_dictionary.h"
#include "msime/lookup/autocorrect.h"
#include "msime/resources/dictionary.h"
#include "msime/types/candidate.h"

#include <cstdint>
#include <string>
#include <vector>

namespace msime {

struct DecodeOptions {
    uint32_t fuzzy_rules = 0;
    bool jianpin_enabled = true;
    bool sentence_enabled = true;
    CorrectionRules correction;
    bool correction_marker = true;
    bool allow_partial = true;
    size_t max_candidates = 80;
};

std::vector<Candidate> decode_quanpin(const std::string &input, const Dictionary &dict, const UserDictionary &user,
                                      const DecodeOptions &options);

std::vector<Candidate> decode_readings(const std::vector<std::vector<std::string>> &readings,
                                       const std::string &partial_tail, int units_per_syllable, const Dictionary &dict,
                                       const UserDictionary &user, const DecodeOptions &options);

} // namespace msime
