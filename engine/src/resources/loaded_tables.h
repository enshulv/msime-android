#pragma once

#include "msime/resources/local_tables.h"

#include <string>
#include <vector>

namespace msime {

struct LocalTables {
    bool loaded = false;
    struct EmojiKey {
        std::string key;
        std::string emoji;
        int order = 0;
    };
    struct KaomojiKey {
        std::string key;
        std::string text;
        int order = 0;
    };
    std::vector<EmojiKey> emoji_keys;
    std::vector<KaomojiKey> kaomoji_keys;
    std::vector<std::string> emoji_catalog;
    std::vector<std::string> emoji_category_names;
    std::vector<std::vector<std::string>> emoji_category_items;
    std::vector<SymbolGroup> symbol_groups;
    struct SymbolCode {
        std::string code;
        std::string symbol;
    };
    struct Radical {
        std::string code;
        std::string character;
        std::string readings;
    };
    std::vector<SymbolCode> symbol_codes;
    std::string directory;
};

const LocalTables &loaded_tables();
const std::vector<LocalTables::Radical> &radical_table();

} // namespace msime
