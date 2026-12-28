#pragma once

#include "msime/lookup/autocorrect.h"
#include "msime/lookup/lattice.h"

#include <string>
#include <vector>

namespace msime {

Candidate corrected_candidate(const std::string &input, const CorrectedReading &reading, const std::string &text,
                              const std::string &key, const DecodeOptions &options);

std::vector<Candidate> decode_corrections(const std::string &input, const Dictionary &dict,
                                          const DecodeOptions &options);

bool spells_syllables_and_initials(const LooseCut &cut);

void yield_to_spelled_reading(std::vector<Candidate> &candidates, const std::string &input, const Dictionary &dict);

void lead_with_one_swap(std::vector<Candidate> &candidates, const std::string &input, const Dictionary &dict,
                        const DecodeOptions &options);

void keep_respaced_behind_the_spelled_reading(std::vector<Candidate> &candidates, const std::string &input);

void put_first(std::vector<Candidate> &candidates, Candidate row);

bool is_vulgar(const std::string &text);

void drop_vulgar_corrections(std::vector<Candidate> &candidates);

void lead_with_correction(std::vector<Candidate> &candidates, Candidate row, const Dictionary &dict,
                          bool yields_to_abbreviations);

void yield_rare_abbreviations(std::vector<Candidate> &candidates, const std::string &input, const Dictionary &dict);

void mark_umlaut_spellings(std::vector<Candidate> &candidates, const std::string &input, const DecodeOptions &options);

} // namespace msime
