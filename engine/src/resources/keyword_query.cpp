#include "msime/resources/local_tables.h"

#include "msime/utf8.h"
#include "resources/loaded_tables.h"

#include <algorithm>
#include <sstream>
#include <unordered_set>

namespace msime {

namespace {

bool keyword_matches(const char *keywords, const std::string &query) {
    if (query.empty()) return false;
    std::istringstream stream(keywords);
    std::string token;
    const bool query_is_ascii = static_cast<unsigned char>(query[0]) < 0x80;
    while (stream >> token) {
        if (token == query) return true;
        // Chinese keyword: substring match (e.g. "微笑" matches "微笑").
        if (!query_is_ascii && token.find(query) != std::string::npos) return true;
    }
    return false;
}

std::vector<LocalCandidate> every_kaomoji(const std::vector<LocalTables::KaomojiKey> &keys, size_t limit) {
    std::vector<const LocalTables::KaomojiKey *> ordered;
    ordered.reserve(keys.size());
    for (const auto &entry : keys) ordered.push_back(&entry);
    std::stable_sort(ordered.begin(), ordered.end(), [](const auto *a, const auto *b) { return a->order < b->order; });
    std::vector<LocalCandidate> out;
    std::unordered_set<std::string> seen;
    for (const auto *entry : ordered) {
        if (out.size() >= limit) break;
        if (seen.insert(entry->text).second) out.push_back({entry->text, ""});
    }
    return out;
}

} // namespace

std::vector<LocalCandidate> query_symbols(const std::string &keyword, size_t limit) {
    std::vector<LocalCandidate> out;
    if (keyword.empty()) return out;
    for (const auto &group : symbol_groups()) {
        for (const auto &symbol : group.symbols) {
            if (out.size() >= limit) return out;
            out.push_back({symbol, group.name});
        }
    }
    return out;
}

std::vector<LocalCandidate> query_emoji(const std::string &keyword, size_t limit) {
    std::vector<LocalCandidate> out;
    const auto &t = loaded_tables();
    if (t.loaded && !t.emoji_keys.empty()) {
        if (keyword.empty()) {
            for (const auto &emoji : t.emoji_catalog) {
                out.push_back({emoji, ""});
                if (out.size() >= limit) return out;
            }
            return out;
        }
        const std::string query = to_lower_ascii(keyword);
        std::unordered_set<std::string> seen;
        // Pass 1: exact keyword (pinyin or hanzi keyword), Pass 2: prefix.
        for (int pass = 0; pass < 2 && out.size() < limit; ++pass) {
            for (const auto &entry : t.emoji_keys) {
                bool match = pass == 0 ? entry.key == query : (query.size() >= 2 && starts_with(entry.key, query));
                if (!match) continue;
                if (!seen.insert(entry.emoji).second) continue;
                out.push_back({entry.emoji, ""});
                if (out.size() >= limit) return out;
            }
        }
        if (!out.empty()) return out;
    }
    for (const auto &entry : emoji_table()) {
        if (keyword.empty() || keyword_matches(entry.keywords, keyword)) {
            out.push_back({entry.emoji, ""});
            if (out.size() >= limit) break;
        }
    }
    return out;
}

std::vector<LocalCandidate> query_kaomoji(const std::string &keyword, size_t limit) {
    std::vector<LocalCandidate> out;
    const auto &t = loaded_tables();
    if (t.loaded && !t.kaomoji_keys.empty() && keyword.empty()) return every_kaomoji(t.kaomoji_keys, limit);
    if (t.loaded && !t.kaomoji_keys.empty()) {
        const std::string query = to_lower_ascii(keyword);
        std::unordered_set<std::string> seen;
        for (int pass = 0; pass < 2 && out.size() < limit; ++pass) {
            for (const auto &entry : t.kaomoji_keys) {
                bool match = pass == 0 ? entry.key == query : (query.size() >= 2 && starts_with(entry.key, query));
                if (!match) continue;
                if (!seen.insert(entry.text).second) continue;
                out.push_back({entry.text, ""});
                if (out.size() >= limit) return out;
            }
        }
        if (!out.empty()) return out;
    }
    for (const auto &entry : kaomoji_table()) {
        if (keyword.empty() || keyword_matches(entry.keywords, keyword)) {
            out.push_back({entry.text, ""});
            if (out.size() >= limit) break;
        }
    }
    return out;
}

} // namespace msime
