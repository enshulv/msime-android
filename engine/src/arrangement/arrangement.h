#pragma once

#include "msime/learning/user_dictionary.h"
#include "msime/types/candidate.h"
#include "msime/types/candidate_group.h"
#include "msime/types/external_placement.h"
#include "msime/types/key_result.h"
#include "msime/types/offer.h"
#include "query/query.h"

#include <string>
#include <vector>

namespace msime {
namespace arrangement {

inline constexpr size_t kListLimit = 96;

struct External {
    std::string source;
    std::string text;
    std::string annotation;
    ExternalPlacement placement = ExternalPlacement::Second;
    std::string key{};
};

void rank_candidates(std::vector<Candidate> &candidates, size_t limit);
void list_longer_words_first(std::vector<Candidate> &candidates);

void limit_list(std::vector<Candidate> &candidates, size_t limit);

void raise_added(std::vector<Candidate> &candidates);
const Candidate *leader(const std::vector<Candidate> &candidates);
void rank(std::vector<Candidate> &candidates);
std::vector<Candidate> combine(std::vector<CandidateGroup> groups);
void place_completions(std::vector<Candidate> &candidates);
void apply_learned(std::vector<Candidate> &candidates, const UserDictionary *user);
Candidate date_menu_entry(const Candidate &format);
std::vector<Candidate> to_candidates(const std::vector<Offer> &offers, Source source, int consumed);
Candidate raw_candidate(const CompositionView &composition);
bool from_code_table(const Candidate &candidate);
std::string sole_code_word(const std::vector<Candidate> &candidates, const std::string &code);
bool leads_with_word(const std::vector<Candidate> &candidates);
bool restarts(KeyAction action, const std::vector<Candidate> &candidates);
void apply_order(std::vector<Candidate> &candidates, const std::vector<std::string> &texts);
void place_sentence(std::vector<Candidate> &candidates, const Candidate &row);
void insert_external(std::vector<Candidate> &candidates, std::vector<External> externals, int consumed);

} // namespace arrangement
} // namespace msime
