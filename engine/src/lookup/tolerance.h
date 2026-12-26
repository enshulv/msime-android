#pragma once

#include "msime/lookup/lattice.h"
#include "msime/lookup/sentence.h"
#include "msime/types/candidate.h"

#include <optional>
#include <string>
#include <vector>

namespace msime {

struct Abbreviation {
    size_t length = 0;
    size_t abbreviated = 0;
    SpanWords words;
};

std::optional<Candidate> likelier_correction(const std::string &input, const std::vector<Segments> &typed,
                                             const std::vector<Candidate> &listed, const Dictionary &dict,
                                             const UserDictionary &user, const DecodeOptions &options);

std::optional<Candidate> tolerated_sentence(const std::string &input, const std::vector<Abbreviation> &abbreviations,
                                            const std::vector<Candidate> &listed, const Dictionary &dict,
                                            const UserDictionary &user, const DecodeOptions &options);

} // namespace msime
