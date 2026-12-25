#pragma once

#include "msime/learning/user_dictionary.h"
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
    bool user = false;
};

// Words read exactly as the given space-separated syllables, best first.
using ZhuyinWords = std::function<std::vector<ZhuyinWord>(const std::string &reading)>;

// Splits the syllables into words: most squared word lengths first, then most weight. Fixed spans stay whole.
std::vector<Segment> convert_zhuyin(const std::vector<std::string> &syllables, const std::vector<FixedSpan> &fixed,
                                    const ZhuyinWords &words);

// The whole conversion followed by the words that can replace each tail, with the conversion's segments.
Conversion decode_zhuyin(const std::string &keys, const ZhuyinParse &parse, const std::vector<FixedSpan> &fixed,
                         const Dictionary *dict, const UserDictionary &user);

} // namespace msime
