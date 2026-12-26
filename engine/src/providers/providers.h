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

std::vector<Offer> english(const Query &query, const Spelling &spelling);
std::vector<Offer> t9_english(const Query &query, T9Index &index);
std::vector<Offer> date_time(const Query &query, const Spelling &spelling);
std::vector<Offer> emoji(const Query &query, const Spelling &spelling);
std::vector<Offer> kaomoji(const Query &query, const Spelling &spelling);
std::vector<Offer> quick_phrase(const Query &query, const Spelling &spelling);
std::vector<Offer> literal(const Query &query);

} // namespace providers

} // namespace msime
