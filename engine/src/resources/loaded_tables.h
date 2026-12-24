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
};

const LocalTables &loaded_tables();

} // namespace msime
