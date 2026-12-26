#pragma once

#include "msime/resources/dictionary.h"
#include "msime/types/candidate.h"

#include <set>
#include <string>
#include <string_view>
#include <utility>
#include <vector>

namespace msime {

constexpr size_t kEnglishLimit = 1000;

std::string follow_case(const std::string &word, const std::string &typed);

using RecordedWords = std::set<std::pair<std::string_view, std::string_view>>;

constexpr int kExactEnglishPhrase = 1;

int english_segment(const Candidate &candidate, const std::string &lower);

std::vector<const WordItem *> listable_words(const std::vector<const WordItem *> &found, const RecordedWords &recorded,
                                             const std::string &typed, const std::vector<std::string> &listed_ahead);

} // namespace msime
