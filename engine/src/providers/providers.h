#pragma once

#include "msime/resources/t9_index.h"
#include "msime/types/offer.h"
#include "query/query.h"

#include <string>
#include <vector>

namespace msime {

namespace providers {

std::vector<Offer> pinyin_english(const Query &query, const std::string &pinyin);
std::vector<Offer> t9_english(const Query &query, T9Index &index);

inline bool quanpin_letters(const Query &query) {
    return query.options.scheme == InputScheme::Quanpin &&
           query.raw.find_first_not_of("abcdefghijklmnopqrstuvwxyz") == std::string::npos;
}

} // namespace providers

} // namespace msime
