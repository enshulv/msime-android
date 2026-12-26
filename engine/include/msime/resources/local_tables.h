#pragma once

#include "msime/types/local.h"

#include <cstddef>
#include <cstdint>
#include <optional>
#include <string>
#include <vector>

namespace msime {

// ---------- Symbol / emoji / kaomoji tables ----------

struct SymbolGroup {
    std::string name;
    std::vector<std::string> symbols;
};
const std::vector<SymbolGroup> &symbol_groups();

struct EmojiEntry {
    const char *keywords; // space separated pinyin / english / hanzi keywords
    const char *emoji;
};
const std::vector<EmojiEntry> &emoji_table();

struct KaomojiEntry {
    const char *keywords;
    const char *text;
};
const std::vector<KaomojiEntry> &kaomoji_table();

// Loads the rich emoji / kaomoji / symbol tables exported from
// MSIME-Windows others.db (emoji.tsv, kaomoji.tsv, symbols.tsv,
// emoji_catalog.tsv) from `dir`. Falls back to the built-in tables when the
// files are absent.
void load_local_tables(const std::string &dir);
bool is_sensitive_word(const std::string &text);
std::optional<int64_t> syllable_frequency(const std::string &syllable);
bool local_tables_loaded();

// Emoji picker categories (from emoji_catalog.tsv).
int emoji_category_count();
std::string emoji_category_name(int index);
std::vector<std::string> emoji_category_items(int index, size_t limit = 200);

// Query symbols / emoji / kaomoji by keyword (exact or prefix match on any
// keyword token).
std::vector<LocalCandidate> query_symbols(const std::string &keyword, size_t limit = 16);
std::vector<LocalCandidate> query_emoji(const std::string &keyword, size_t limit = 16);
std::vector<LocalCandidate> query_kaomoji(const std::string &keyword, size_t limit = 16);

struct RadicalMatch {
    std::string character;
    std::string readings;
};

std::vector<std::string> symbols_by_code(const std::vector<std::string> &codes, size_t limit);
std::vector<std::string> mixable_symbols(const std::string &code, size_t limit);
std::vector<std::string> emoji_by_code(const std::vector<std::string> &codes, const std::vector<std::string> &exact,
                                       size_t limit);
std::vector<std::string> kaomoji_by_code(const std::vector<std::string> &codes, const std::vector<std::string> &exact,
                                         size_t limit);
std::vector<RadicalMatch> radicals_by_code(const std::vector<std::string> &codes,
                                           const std::vector<std::string> &prefixes, size_t limit);

} // namespace msime
