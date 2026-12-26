#include "learning/legacy_dictionary.h"

#include "learning/line_format.h"
#include "msime/syllables.h"
#include "msime/utf8.h"

#include <algorithm>
#include <cmath>
#include <cstdlib>
#include <map>

namespace msime {
namespace learning {

namespace {

constexpr int64_t kPinnedCount = 10000000;
constexpr int64_t kAddedUnits = 10000;
constexpr double kHighestUnits = 1e12;

struct Line {
    std::string key;
    std::string text;
    int64_t count = 1;
};

struct Placed {
    EntryId id;
    int64_t count = 1;
    int64_t dictionary_units = 0;
};

bool has_bopomofo(const std::string &key) {
    const std::u16string units = utf8_to_utf16(key);
    return std::any_of(units.begin(), units.end(), [](char16_t unit) { return unit >= 0x3105 && unit <= 0x312F; });
}

std::vector<Line> parse(std::string_view content, bool &bad) {
    std::vector<Line> lines;
    std::map<std::pair<std::string, std::string>, size_t> seen;
    for (const std::string_view raw : split_on(content, '\n')) {
        if (raw.empty() || raw.front() == '#') continue;
        const auto parts = split_on(raw, '\t');
        Line line{std::string(parts[0]), std::string(parts.size() >= 2 ? parts[1] : std::string_view()), 1};
        if (line.text.empty() || !is_plain_text(line.key) || !is_plain_text(line.text)) {
            bad = true;
            continue;
        }
        if (parts.size() >= 3) line.count = std::max(1, std::atoi(std::string(parts[2]).c_str()));
        const auto found = seen.emplace(std::make_pair(line.key, line.text), lines.size());
        if (found.second) {
            lines.push_back(std::move(line));
        } else {
            lines[found.first->second].count = line.count;
        }
    }
    return lines;
}

std::string initials(const Segments &segments) {
    std::string out;
    for (const auto &segment : segments) {
        if (!segment.empty()) out.push_back(segment[0]);
    }
    return out;
}

bool complete_pinyin(const std::string &key, const std::string &text) {
    const Segments segments = split_key(key);
    if (segments.size() != utf8_char_count(text)) return false;
    return std::all_of(segments.begin(), segments.end(),
                       [](const std::string &segment) { return is_complete_syllable(segment); });
}

std::vector<Placed> classify(const Line &line, const LegacyCatalog &catalog) {
    const auto placed = [&](DictionaryKind kind, const std::string &key, int64_t units) {
        return Placed{{kind, key, line.text}, line.count, units};
    };
    if (has_bopomofo(line.key)) {
        return {placed(DictionaryKind::Zhuyin, line.key,
                       catalog.weight(DictionaryKind::Zhuyin, line.key, line.text).value_or(0))};
    }
    if (const auto units = catalog.weight(DictionaryKind::Pinyin, line.key, line.text)) {
        return {placed(DictionaryKind::Pinyin, line.key, *units)};
    }
    std::vector<Placed> in_tables;
    for (const DictionaryKind kind : {DictionaryKind::Wubi86, DictionaryKind::Wubi98, DictionaryKind::WubiNewCentury}) {
        if (const auto units = catalog.weight(kind, line.key, line.text)) {
            in_tables.push_back(placed(kind, line.key, *units));
        }
    }
    if (!in_tables.empty()) return in_tables;

    std::string typed = line.key;
    typed.erase(std::remove(typed.begin(), typed.end(), '\''), typed.end());
    const std::pair<std::string, int64_t> *best = nullptr;
    const auto readings = catalog.pinyin_readings(line.text);
    for (const auto &reading : readings) {
        const bool matches = starts_with(reading.first, line.key) || initials(split_key(reading.first)) == typed;
        if (matches && (!best || reading.second > best->second)) best = &reading;
    }
    if (best) return {placed(DictionaryKind::Pinyin, best->first, best->second)};
    if (complete_pinyin(line.key, line.text)) return {placed(DictionaryKind::Pinyin, line.key, 0)};
    return {};
}

double boosted_units(const Placed &word) {
    return static_cast<double>(std::max<int64_t>(word.dictionary_units, 1)) * 100.0 *
           std::pow(static_cast<double>(word.count) + 1.0, 2.5);
}

EntryRecord entry(const Placed &word, int64_t weight) {
    const bool known = word.dictionary_units > 0;
    return {word.id, weight, word.dictionary_units * kWeightUnit, known ? Origin::Learned : Origin::Added, 0};
}

using Reading = std::pair<DictionaryKind, std::string>;

std::vector<Record> weighed(std::vector<Placed> words, const LegacyCatalog &catalog) {
    std::stable_sort(words.begin(), words.end(), [](const Placed &a, const Placed &b) {
        if (a.count != b.count) return a.count > b.count;
        return a.id.text < b.id.text;
    });

    std::vector<Record> records;
    std::map<Reading, int64_t> top;
    std::vector<const Placed *> pinned;
    int64_t below_cap = static_cast<int64_t>(kHighestUnits) * kWeightUnit;
    for (const Placed &word : words) {
        if (word.count >= kPinnedCount) {
            pinned.push_back(&word);
            continue;
        }
        int64_t weight = kAddedUnits * kWeightUnit;
        if (word.dictionary_units > 0) {
            const double units = boosted_units(word);
            if (units >= kHighestUnits) {
                weight = below_cap;
                below_cap -= kWeightUnit;
            } else {
                weight = static_cast<int64_t>(std::llround(units)) * kWeightUnit;
            }
        }
        int64_t &highest = top[{word.id.kind, word.id.key}];
        highest = std::max(highest, weight);
        records.emplace_back(entry(word, weight));
    }
    for (auto it = pinned.rbegin(); it != pinned.rend(); ++it) {
        const Placed &word = **it;
        int64_t &highest = top[{word.id.kind, word.id.key}];
        highest = std::max(highest, catalog.top(word.id.kind, word.id.key) * kWeightUnit) + kWeightUnit;
        records.emplace_back(entry(word, highest));
    }
    return records;
}

} // namespace

LegacyWords read_legacy_words(std::string_view content, const UserState &state, const LegacyCatalog &catalog) {
    LegacyWords legacy;
    std::vector<Placed> words;
    std::map<std::pair<Reading, std::string>, size_t> seen;
    for (const Line &line : parse(content, legacy.has_unimported_lines)) {
        const std::vector<Placed> placed = classify(line, catalog);
        if (placed.empty()) {
            legacy.has_unimported_lines = true;
            ++legacy.unplaced;
        }
        for (const Placed &word : placed) {
            if (state.entry(word.id) || state.deleted(word.id)) continue;
            const auto found =
                seen.emplace(std::make_pair(Reading{word.id.kind, word.id.key}, word.id.text), words.size());
            if (found.second) {
                words.push_back(word);
            } else {
                words[found.first->second].count = std::max(words[found.first->second].count, word.count);
            }
        }
    }
    legacy.records = weighed(std::move(words), catalog);
    return legacy;
}

} // namespace learning
} // namespace msime
