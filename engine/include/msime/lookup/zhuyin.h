#pragma once

#include "msime/resources/dictionary.h"
#include "msime/types/conversion.h"
#include "msime/types/reading.h"
#include "msime/types/segment.h"

#include <cstdint>
#include <functional>
#include <string>
#include <vector>

namespace msime {

struct ZhuyinWord {
    std::string text;
    int64_t weight = 0;
    int32_t dictionary_weight = 0;
};

// Words read exactly as the given space-separated syllables, best first.
using ZhuyinWords = std::function<std::vector<ZhuyinWord>(const std::string &reading)>;

// Splits the syllables into words: most squared word lengths first, then most weight. Fixed spans stay whole.
// A whole result that the dictionary has withdrawn gives way to the next best one.
std::vector<Segment> convert_zhuyin(const std::vector<std::string> &syllables, const std::vector<FixedSpan> &fixed,
                                    const ZhuyinWords &words, const Dictionary *withdrawals = nullptr);

// The whole conversion followed by the words that can replace each tail, with the conversion's segments.
Conversion decode_zhuyin(const std::string &keys, const ZhuyinParse &parse, const std::vector<FixedSpan> &fixed,
                         const Dictionary *dict);

} // namespace msime
