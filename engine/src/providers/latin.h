#pragma once

#include "msime/learning/user_dictionary.h"
#include "msime/resources/latin_words.h"
#include "msime/types/offer.h"

#include <functional>
#include <string>
#include <vector>

namespace msime {
namespace providers {

using SyllableCodes = std::function<std::vector<std::string>(const std::string &syllable)>;

std::vector<LatinWord> user_latin_words(const UserDictionary &user);
std::vector<LatinWord> seeded_latin_words(const UserDictionary &user, const std::string &input,
                                          const SyllableCodes &codes_of);

std::vector<Offer> latin(const std::vector<LatinWord> &words, const std::string &input, const SyllableCodes &codes_of,
                         const std::vector<LatinWord> &mine = {}, const std::vector<LatinWord> &seeded = {});

} // namespace providers
} // namespace msime
