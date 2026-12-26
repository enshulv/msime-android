#pragma once

#include "msime/learning/user_dictionary.h"
#include "msime/resources/helpcode.h"
#include "msime/types/candidate.h"
#include "msime/types/candidate_group.h"
#include "msime/types/external_placement.h"
#include "msime/types/helpcode_split.h"
#include "msime/types/key_result.h"
#include "msime/types/offer.h"
#include "query/query.h"

#include <string>
#include <vector>

namespace msime {
namespace arrangement {

struct SourceRule {
    const char *source;
    double base;
    double scale;
};

struct External {
    std::string source;
    std::string text;
    std::string annotation;
    ExternalPlacement placement = ExternalPlacement::Second;
};

void blend_pinyin_english(std::vector<Candidate> &candidates, const std::vector<Offer> &offers, int consumed);
void append_t9_english(std::vector<Candidate> &candidates, const std::vector<Offer> &offers, int consumed);
void rank_candidates(std::vector<Candidate> &candidates, size_t limit);
const Candidate *leader(const std::vector<Candidate> &candidates);
void rank(std::vector<Candidate> &candidates);
std::vector<Candidate> combine(std::vector<CandidateGroup> groups);
void apply_helpcode(std::vector<Candidate> &candidates, const HelpcodeSplit &split, const HelpcodeTable *table);
void place_completions(std::vector<Candidate> &candidates);
void apply_learned(std::vector<Candidate> &candidates, const UserDictionary *user);
void place(std::vector<Candidate> &mixed, const Query &query, const std::vector<Offer> &offers, const SourceRule &rule);
std::vector<Candidate> merge(std::vector<Candidate> mixed, std::vector<Candidate> main, const Query &query);
std::string sole_code_word(const std::vector<Candidate> &candidates, const std::string &code);
bool restarts(KeyAction action, const std::vector<Candidate> &candidates);
void insert_external(std::vector<Candidate> &candidates, std::vector<External> externals, int consumed);

} // namespace arrangement
} // namespace msime
