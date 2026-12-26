#pragma once

#include "composition/composition.h"
#include "msime/options.h"
#include "msime/resources/dictionary.h"
#include "msime/resources/helpcode.h"
#include "msime/shuangpin/tables.h"
#include "msime/types/helpcode_split.h"

#include <string>

namespace msime {

struct ShuangpinTyping {
    const ShuangpinProfile &profile;
    const SessionOptions &options;
    const HelpcodeTable &table;
    const Dictionary *dictionary;
    const CompositionView &composition;
};

struct Triggers {
    bool backtick = false;
    bool semicolon = false;
    bool uppercase = false;

    bool any() const { return backtick || semicolon || uppercase; }
    bool symbol(char ch) const { return (backtick && ch == '`') || (semicolon && ch == ';'); }
};

struct HelpcodeRules {
    bool direct_tail = false;
    bool direct_tail_double = true;
    Triggers tail;
    Triggers mid;
    bool direct = false;
    bool slash = false;
    bool uppercase_end = false;
    Triggers end;
};

HelpcodeRules shuangpin_helpcode_rules(const SessionOptions &options);
HelpcodeSplit split_shuangpin_helpcode(const ShuangpinTyping &typing);
HelpcodeSplit split_direct_helpcode(const ShuangpinTyping &typing, const HelpcodeRules &rules);
bool shuangpin_complete(const ShuangpinProfile &profile, const std::string &pinyin);

} // namespace msime
