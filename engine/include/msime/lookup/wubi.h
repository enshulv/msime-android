#pragma once

#include "msime/resources/dictionary.h"
#include "msime/types/candidate.h"
#include "msime/types/dictionary_kind.h"

#include <string>
#include <vector>

namespace msime {

std::vector<Candidate> decode_wubi(const std::string &code, const Dictionary &wubi, bool wildcard);
DictionaryKind wubi_kind(const Dictionary &table);
bool is_wubi_code(const std::string &text);
std::string wubi_full_code(const std::string &text, const Dictionary &wubi);

} // namespace msime
