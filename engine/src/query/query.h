#pragma once

#include "composition/composition.h"
#include "msime/learning/quick_phrases.h"
#include "msime/learning/user_dictionary.h"
#include "msime/options.h"
#include "msime/resources/dictionary.h"
#include "msime/resources/helpcode.h"
#include "msime/resources/japanese_dictionary.h"
#include "msime/types/local.h"
#include "msime/types/scheme_traits.h"

#include <string>

namespace msime {

struct Resources {
    const Dictionary *dictionary = nullptr;
    const Dictionary *english = nullptr;
    const Dictionary *wubi = nullptr;
    const Dictionary *zhuyin = nullptr;
    const HelpcodeTable *helpcode = nullptr;
    const UserDictionary *user = nullptr;
    const QuickPhrases *phrases = nullptr;
    const LunarCalendar *lunar = nullptr;
    const JapaneseDictionary *japanese = nullptr;

    void trim_word_caches() const {
        for (const Dictionary *table : {dictionary, english, wubi, zhuyin}) {
            if (table) table->trim();
        }
    }
};

struct Query {
    CompositionView composition;
    const SessionOptions &options;
    SchemeTraits traits;
    const Resources &resources;
    LocalDateTime now;
    const std::string &context;
};

} // namespace msime
