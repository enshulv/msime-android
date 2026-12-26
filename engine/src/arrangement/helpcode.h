#pragma once

#include "msime/resources/helpcode.h"
#include "msime/types/candidate.h"
#include "msime/types/helpcode_split.h"

#include <cstddef>
#include <string>
#include <vector>

namespace msime {
namespace arrangement {

bool helpcode_fits_word(const HelpcodeTable &table, const std::string &code, const std::string &text);
bool helpcode_fits_syllables(const HelpcodeTable &table, const std::vector<std::string> &codes, const std::string &text,
                             size_t first_syllable);
void order_by_helpcode(std::vector<Candidate> &candidates, const HelpcodeSplit &split, const HelpcodeTable &table,
                       std::vector<Candidate> literal);
void annotate_helpcode(std::vector<Candidate> &candidates, const HelpcodeTable &table, bool second_uppercase_only);

} // namespace arrangement
} // namespace msime
