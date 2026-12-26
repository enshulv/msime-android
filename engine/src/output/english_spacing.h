#pragma once

#include "msime/options.h"

#include <string>

namespace msime {

std::string after_word(const std::string &text, const SessionOptions &options, bool spaced = false);

} // namespace msime
