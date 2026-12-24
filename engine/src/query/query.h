#pragma once

#include "msime/learning/quick_phrases.h"
#include "msime/learning/user_dictionary.h"
#include "msime/options.h"
#include "msime/resources/dictionary.h"
#include "msime/resources/helpcode.h"
#include "msime/types/local.h"

#include <string>

namespace msime {

struct Resources {
    const Dictionary *dictionary = nullptr;
    const Dictionary *english = nullptr;
    const Dictionary *wubi = nullptr;
    const Dictionary *zhuyin = nullptr;
    const HelpcodeTable *helpcode = nullptr;
    UserDictionary *user = nullptr;
    QuickPhrases *phrases = nullptr;
};

struct Query {
    const std::string &raw;
    const std::string &display_raw;
    const SessionOptions &options;
    const Resources &resources;
    LocalDateTime now;
    const std::string &context;
};

} // namespace msime
