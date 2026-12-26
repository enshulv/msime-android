#pragma once

#include "msime/resources/latin_words.h"
#include "msime/syllables.h"

#include <cstdint>
#include <functional>
#include <optional>
#include <string>
#include <string_view>
#include <vector>

namespace msime {

struct SentenceWord {
    size_t start = 0;
    size_t cells = 0;
    std::string text;
    int64_t weight = 0;
};

struct LatinPath {
    Segments syllables;
    std::vector<SentenceWord> words;
};

using TypedCodes = std::function<std::vector<std::string>(const std::string &syllable)>;

std::optional<LatinPath> latin_path(std::string_view typed, const std::vector<LatinWord> &words,
                                    const TypedCodes &codes_of);

} // namespace msime
