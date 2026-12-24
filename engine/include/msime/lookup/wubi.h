#pragma once

#include "msime/resources/dictionary.h"
#include "msime/types/candidate.h"

#include <string>
#include <vector>

namespace msime {

std::vector<Candidate> decode_wubi(const std::string &code, const Dictionary &wubi, bool wildcard);
std::string wubi_full_code(const std::string &text, const Dictionary &wubi);

} // namespace msime
