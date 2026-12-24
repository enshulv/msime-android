#pragma once

#include "msime/types/helpcode_split.h"
#include "query/query.h"

#include <string>

namespace msime {

HelpcodeSplit split_helpcode(const Query &query, std::string &pinyin);

} // namespace msime
