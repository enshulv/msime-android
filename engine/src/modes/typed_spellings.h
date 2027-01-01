#pragma once

#include "msime/options.h"

#include <string>
#include <string_view>
#include <vector>

namespace msime {

struct TypedSpellings {
    std::vector<std::string> all;
    std::vector<std::string> preferred;
};

std::vector<std::string> full_pinyin_of(const SessionOptions &options, std::string_view code);
std::vector<std::string> open_pinyin_of(const SessionOptions &options, std::string_view code);
TypedSpellings typed_spellings(const SessionOptions &options, std::string_view code);

} // namespace msime
