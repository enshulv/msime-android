#pragma once

#include "msime/types/candidate.h"

#include <cstddef>
#include <optional>
#include <string>
#include <utility>
#include <vector>

namespace msime {
namespace arrangement {

struct MixedSources {
    std::vector<Candidate> ordinary;
    std::vector<Candidate> phrases;
    std::vector<Candidate> phrase_hints;
    std::vector<Candidate> latin;
    std::vector<Candidate> dates;
    std::optional<Candidate> date_menu;
    std::vector<Candidate> english;
    std::vector<Candidate> emoji;
    std::vector<Candidate> kaomoji;
    std::vector<Candidate> symbols;
    std::vector<Candidate> cloud;
    std::vector<Candidate> second;
    std::vector<Candidate> page_end;
    std::optional<Candidate> literal;
    std::optional<Candidate> trailing_literal;
    std::vector<std::pair<Candidate, int>> numbered;
};

struct MixedContext {
    std::string input;
    bool readable = true;
    bool complete_pinyin = false;
    int page_size = 6;
    int english_first_page_count = 1;
    size_t shortest_completion = 0;
    bool date_leads = false;
    std::optional<int> learned_english_position;
    int phrase_step = 0;
};

void put(MixedSources &sources, Blend blend, std::vector<Candidate> rows);
std::vector<Candidate> arrange(MixedSources sources, const MixedContext &context);

} // namespace arrangement
} // namespace msime
