#include "resources/loaded_tables.h"

#include "msime/syllables.h"
#include "msime/utf8.h"

#include <algorithm>
#include <tuple>
#include <unordered_set>

namespace msime {

namespace {

template <typename Entry> struct KeyedHit {
    const Entry *entry;
    bool exact;
};

bool contains(const std::vector<std::string> &list, const std::string &value) {
    return std::find(list.begin(), list.end(), value) != list.end();
}

template <typename Entry>
std::vector<KeyedHit<Entry>> keyed_hits(const std::vector<Entry> &sorted, const std::vector<std::string> &codes,
                                        const std::vector<std::string> &exact) {
    std::vector<KeyedHit<Entry>> hits;
    for (const auto &code : codes) {
        if (code.empty()) continue;
        auto found = std::lower_bound(sorted.begin(), sorted.end(), code,
                                      [](const Entry &entry, const std::string &key) { return entry.key < key; });
        for (; found != sorted.end() && starts_with(found->key, code); ++found) {
            hits.push_back({&*found, contains(exact, found->key)});
        }
    }
    return hits;
}

template <typename Entry, typename Text>
std::vector<std::string> ranked(std::vector<KeyedHit<Entry>> hits, Text text, size_t limit) {
    std::stable_sort(hits.begin(), hits.end(), [](const KeyedHit<Entry> &a, const KeyedHit<Entry> &b) {
        return std::make_tuple(!a.exact, a.entry->order) < std::make_tuple(!b.exact, b.entry->order);
    });
    std::vector<std::string> out;
    std::unordered_set<std::string> seen;
    for (const auto &hit : hits) {
        if (out.size() >= limit) break;
        if (seen.insert(text(*hit.entry)).second) out.push_back(text(*hit.entry));
    }
    return out;
}

std::string initials_of(const std::string &pinyin) {
    std::string out;
    for (const auto &syllable : cut_min_segments(pinyin)) {
        if (!syllable.empty()) out += syllable.front();
    }
    return out;
}

void demote_abbreviations(std::vector<KeyedHit<LocalTables::KaomojiKey>> &hits,
                          const std::vector<LocalTables::KaomojiKey> &all) {
    std::unordered_set<std::string> wanted;
    for (const auto &hit : hits) {
        if (hit.exact) wanted.insert(hit.entry->text);
    }
    std::unordered_set<std::string> abbreviations;
    for (const auto &entry : all) {
        if (!wanted.count(entry.text)) continue;
        const std::string initials = initials_of(entry.key);
        if (initials != entry.key) abbreviations.insert(initials + '\t' + entry.text);
    }
    for (auto &hit : hits) {
        if (hit.exact && abbreviations.count(hit.entry->key + '\t' + hit.entry->text)) hit.exact = false;
    }
}

} // namespace

std::vector<std::string> emoji_by_code(const std::vector<std::string> &codes, const std::vector<std::string> &exact,
                                       size_t limit) {
    return ranked(
        keyed_hits(loaded_tables().emoji_keys, codes, exact),
        [](const LocalTables::EmojiKey &entry) -> const std::string & { return entry.emoji; }, limit);
}

std::vector<std::string> kaomoji_by_code(const std::vector<std::string> &codes, const std::vector<std::string> &exact,
                                         size_t limit) {
    const auto &all = loaded_tables().kaomoji_keys;
    auto hits = keyed_hits(all, codes, exact);
    demote_abbreviations(hits, all);
    return ranked(
        std::move(hits), [](const LocalTables::KaomojiKey &entry) -> const std::string & { return entry.text; }, limit);
}

std::vector<std::string> symbols_by_code(const std::vector<std::string> &codes, size_t limit) {
    const auto &table = loaded_tables().symbol_codes;
    std::vector<std::string> out;
    std::unordered_set<std::string> seen;
    const auto add = [&](const std::string &symbol) {
        if (out.size() < limit && seen.insert(symbol).second) out.push_back(symbol);
    };
    for (const auto &code : codes) {
        for (const auto &entry : table) {
            if (entry.code == code) add(entry.symbol);
        }
    }
    for (const auto &code : codes) {
        std::vector<const LocalTables::SymbolCode *> longer;
        for (const auto &entry : table) {
            if (entry.code.size() > code.size() && starts_with(entry.code, code)) longer.push_back(&entry);
        }
        std::stable_sort(longer.begin(), longer.end(),
                         [](const auto *a, const auto *b) { return a->code.size() < b->code.size(); });
        for (const auto *entry : longer) add(entry->symbol);
    }
    return out;
}

std::vector<std::string> mixable_symbols(const std::string &code, size_t limit) {
    std::vector<std::string> out;
    for (const auto &entry : loaded_tables().symbol_codes) {
        if (out.size() >= limit) break;
        if (entry.mixable && entry.code == code) out.push_back(entry.symbol);
    }
    return out;
}

std::vector<RadicalMatch> radicals_by_code(const std::vector<std::string> &codes,
                                           const std::vector<std::string> &prefixes, size_t limit) {
    const auto &table = radical_table();
    std::vector<RadicalMatch> out;
    std::unordered_set<std::string> seen;
    const auto collect = [&](const auto &matches) {
        for (const auto &entry : table) {
            if (out.size() >= limit) return;
            if (matches(entry.code) && seen.insert(entry.character).second) {
                out.push_back({entry.character, entry.readings});
            }
        }
    };
    for (const auto &code : codes) collect([&](const std::string &stored) { return stored == code; });
    for (const auto &prefix : prefixes) collect([&](const std::string &stored) { return starts_with(stored, prefix); });
    return out;
}

} // namespace msime
