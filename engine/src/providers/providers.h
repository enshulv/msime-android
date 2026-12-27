#pragma once

#include "msime/resources/t9_index.h"
#include "msime/types/offer.h"
#include "query/query.h"

#include <string>
#include <vector>

namespace msime {

namespace providers {

struct Spelling {
    std::string letters;
    std::string full;
};

int32_t common_english_weight(const Query &query, T9Index &index);

std::vector<Offer> english(const Query &query, const Spelling &spelling);
std::vector<Offer> t9_english(const Query &query, T9Index &index, bool nothing_else);
std::vector<Offer> date_time(const Query &query, const Spelling &spelling);
std::vector<Offer> emoji(const Query &query, const Spelling &spelling);
std::vector<Offer> symbol(const Query &query, const Spelling &spelling);
std::vector<Offer> kaomoji(const Query &query, const Spelling &spelling);
std::vector<Offer> quick_phrase(const Query &query, const Spelling &spelling);
std::vector<Offer> literal(const Query &query);

struct PlacedOffer {
    Offer offer;
    int position = 0;
};

std::vector<PlacedOffer> pack_phrase(const Query &query, size_t limit);
struct GridPhrases {
    std::vector<Offer> whole;
    std::vector<Offer> completions;
};

GridPhrases grid_quick_phrase(const Query &query, const std::string &codes, size_t pack_limit);

} // namespace providers

} // namespace msime
