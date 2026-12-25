#pragma once

#include "msime/types/helpcode_split.h"
#include "query/query.h"
#include "schemes/scheme.h"

#include <string>

namespace msime {

HelpcodeSplit split_helpcode(const Query &query, const Scheme &scheme, std::string &pinyin);

} // namespace msime
