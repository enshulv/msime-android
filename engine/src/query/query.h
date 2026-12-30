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
#include "msime/types/sentence_clock.h"
#include "query/landing_trail.h"

#include <string>
#include <unordered_set>

#include <string>

namespace msime {

struct Resources {
    const Dictionary *dictionary = nullptr;
    const Dictionary *english = nullptr;
    const Dictionary *wubi = nullptr;
    const Dictionary *zhuyin = nullptr;
    HelpcodeTables helpcode;
    const UserDictionary *user = nullptr;
    const QuickPhrases *phrases = nullptr;
    const PlatformServices *platform = nullptr;
    const JapaneseDictionary *japanese = nullptr;
    SentenceClock sentence_clock = &std::chrono::steady_clock::now;

    void trim_word_caches() const {
        for (const Dictionary *table : {dictionary, english, wubi, zhuyin}) {
            if (table) table->trim();
        }
    }
    const LunarCalendar *lunar() const { return platform ? &platform->lunar : nullptr; }
    bool displayable(const std::string &text) const {
        return !platform || !platform->displayable || platform->displayable(text);
    }
};

struct Query {
    CompositionView composition;
    const SessionOptions &options;
    SchemeTraits traits;
    const Resources &resources;
    LocalDateTime now;
    const LandingTrail *landings = nullptr;
    const std::unordered_set<std::string> *kept_as_typed = nullptr;
};

inline const HelpcodeTable *helpcode_table(const Query &query) {
    return query.traits.shuangpin_codes ? query.resources.helpcode.shuangpin : query.resources.helpcode.quanpin;
}

} // namespace msime
