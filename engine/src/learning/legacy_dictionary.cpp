#include "learning/legacy_dictionary.h"

#include "learning/line_format.h"
#include "msime/kana.h"
#include "msime/syllables.h"
#include "msime/utf8.h"

#include <algorithm>
#include <cmath>
#include <cstdlib>
#include <limits>
#include <map>
#include <set>
#include <tuple>

namespace msime {
namespace learning {

namespace {

constexpr int64_t kPinnedCount = 10000000;
constexpr int64_t kAddedUnits = 10000;
constexpr double kHighestUnits = 1e12;
constexpr double kPinnedSinceUnits = 1.01e12;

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

std::optional<std::string> kana_typed(const Line &line) {
    const RomajiResult typed = romaji_to_hiragana(line.key);
    if (typed.kana.empty() || !typed.pending.empty()) return std::nullopt;
    if (line.text != typed.kana && line.text != hiragana_to_katakana(typed.kana)) return std::nullopt;
    return typed.kana;
}

std::optional<std::pair<std::string, int64_t>> english_word(const Line &line, const LegacyCatalog &catalog) {
    if (!std::all_of(line.text.begin(), line.text.end(), is_ascii_letter)) return std::nullopt;
    for (const std::string &key : {line.key, to_lower_ascii(line.text)}) {
        if (const auto units = catalog.weight(DictionaryKind::English, key, line.text)) return {{key, *units}};
    }
    return std::nullopt;
}

std::vector<Placed> classify(const Line &line, const LegacyCatalog &catalog) {
    const auto placed = [&](DictionaryKind kind, const std::string &key, int64_t units) {
        return Placed{{kind, key, line.text}, line.count, units};
    };
    if (has_bopomofo(line.key)) {
        return {placed(DictionaryKind::Zhuyin, line.key,
                       catalog.weight(DictionaryKind::Zhuyin, line.key, line.text).value_or(0))};
    }
    if (const auto kana = kana_typed(line)) return {placed(DictionaryKind::Japanese, *kana, 0)};
    if (const auto english = english_word(line, catalog)) {
        return {placed(DictionaryKind::English, english->first, english->second)};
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

bool lifts_pins_everywhere(DictionaryKind kind) {
    return kind == DictionaryKind::Pinyin || kind == DictionaryKind::Zhuyin;
}

std::vector<Record> weighed(std::vector<Placed> words, const LegacyCatalog &catalog) {
    std::stable_sort(words.begin(), words.end(), [](const Placed &a, const Placed &b) {
        if (a.count != b.count) return a.count > b.count;
        return a.id.text < b.id.text;
    });

    std::vector<Record> records;
    std::vector<const Placed *> pinned;
    int64_t below_cap = static_cast<int64_t>(kHighestUnits) * kWeightUnit;
    for (const Placed &word : words) {
        if (word.id.kind == DictionaryKind::Japanese) {
            records.emplace_back(EntryRecord{word.id, kAddedUnits * kWeightUnit, 0, Origin::Learned, 0});
            continue;
        }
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
        records.emplace_back(entry(word, weight));
    }
    std::map<Reading, int64_t> top;
    for (auto it = pinned.rbegin(); it != pinned.rend(); ++it) {
        const Placed &word = **it;
        if (lifts_pins_everywhere(word.id.kind)) {
            const int64_t above_everything = static_cast<int64_t>(kHighestUnits) + word.dictionary_units + 1;
            EntryRecord record = entry(word, above_everything * kWeightUnit);
            record.unpinned = (word.dictionary_units > 0 ? word.dictionary_units : kAddedUnits) * kWeightUnit;
            if (record.origin == Origin::Added && catalog.listed_under_longer_key &&
                catalog.listed_under_longer_key(word.id.kind, word.id.key, word.id.text)) {
                record.origin = Origin::Learned;
            }
            records.emplace_back(std::move(record));
            continue;
        }
        int64_t &highest = top[{word.id.kind, word.id.key}];
        highest = std::max(highest, catalog.top(word.id.kind, word.id.key) * kWeightUnit) + kWeightUnit;
        records.emplace_back(entry(word, highest));
    }
    return records;
}

class Collected {
  public:
    void add(const Placed &word) {
        const auto found =
            seen_.emplace(std::make_pair(Reading{word.id.kind, word.id.key}, word.id.text), words_.size());
        if (found.second) {
            words_.push_back(word);
        } else {
            words_[found.first->second].count = std::max(words_[found.first->second].count, word.count);
        }
    }

    std::vector<Record> records(const LegacyCatalog &catalog) { return weighed(std::move(words_), catalog); }

  private:
    std::vector<Placed> words_;
    std::map<std::pair<Reading, std::string>, size_t> seen_;
};

bool counts_unused_by_main(DictionaryKind kind) {
    return kind == DictionaryKind::Wubi86 || kind == DictionaryKind::Wubi98 || kind == DictionaryKind::WubiNewCentury ||
           kind == DictionaryKind::English;
}

std::vector<Record> as_they_wait(const UserState &older) {
    std::vector<Record> records = older.records();
    int64_t pins = 0;
    for (Record &record : records) {
        auto *entry = std::get_if<EntryRecord>(&record);
        if (!entry || entry->weight < kPinnedCount || !lifts_pins_everywhere(entry->id.kind)) continue;
        entry->weight = (static_cast<int64_t>(kHighestUnits) + ++pins) * kWeightUnit;
        entry->unpinned = kAddedUnits * kWeightUnit;
    }
    return records;
}

} // namespace

LegacyWords read_legacy_words(std::string_view content, const UserState &state, const LegacyCatalog &catalog) {
    LegacyWords legacy;
    Collected words;
    for (const Line &line : parse(content, legacy.has_unimported_lines)) {
        const std::vector<Placed> placed = classify(line, catalog);
        if (placed.empty()) legacy.has_unimported_lines = true;
        for (const Placed &word : placed) {
            if (!state.entry(word.id) && !state.deleted(word.id)) words.add(word);
        }
    }
    legacy.records = words.records(catalog);
    return legacy;
}

bool complete(const LegacyCatalog &catalog) {
    return catalog.weight && (!catalog.tables_complete || catalog.tables_complete());
}

using Spelling = std::tuple<DictionaryKind, std::string, std::string>;

Spelling spelling_of(const EntryId &id) {
    return {id.kind, id.key, id.text};
}

void stack_above_converted_pins(std::vector<Record> &records) {
    std::map<Spelling, std::pair<int64_t, size_t>> latest;
    for (size_t i = 0; i < records.size(); ++i) {
        const auto *entry = std::get_if<EntryRecord>(&records[i]);
        if (entry && entry->unpinned) latest[spelling_of(entry->id)] = {entry->weight, i};
    }
    std::vector<std::pair<std::pair<int64_t, size_t>, Spelling>> ranked;
    for (const auto &pin : latest) ranked.emplace_back(pin.second, pin.first);
    std::sort(ranked.begin(), ranked.end());
    std::map<Spelling, int64_t> weights;
    for (size_t rank = 0; rank < ranked.size(); ++rank) {
        weights[ranked[rank].second] =
            (static_cast<int64_t>(kPinnedSinceUnits) + static_cast<int64_t>(rank) + 1) * kWeightUnit;
    }
    for (Record &record : records) {
        auto *entry = std::get_if<EntryRecord>(&record);
        if (entry && entry->unpinned) entry->weight = weights.at(spelling_of(entry->id));
    }
}

void carry_over(std::vector<Record> &since, const std::vector<Record> &upgraded,
                const std::map<Spelling, std::vector<EntryId>> &refiled) {
    std::map<Spelling, EntryRecord> converted;
    for (const Record &record : upgraded) {
        if (const auto *entry = std::get_if<EntryRecord>(&record)) converted.emplace(spelling_of(entry->id), *entry);
    }
    const auto now_filed_as = [&](const EntryId &id) {
        const auto found = refiled.find(spelling_of(id));
        return found == refiled.end() ? std::vector<EntryId>{id} : found->second;
    };
    std::vector<Record> carried;
    for (const Record &record : since) {
        if (const auto *deletion = std::get_if<DeleteRecord>(&record)) {
            for (const EntryId &id : now_filed_as(deletion->id)) carried.emplace_back(DeleteRecord{id, deletion->time});
        } else if (const auto *removal = std::get_if<RemoveRecord>(&record)) {
            for (const EntryId &id : now_filed_as(removal->id)) carried.emplace_back(RemoveRecord{id});
        } else if (const auto *entry = std::get_if<EntryRecord>(&record)) {
            for (const EntryId &id : now_filed_as(entry->id)) {
                EntryRecord moved = *entry;
                moved.id = id;
                const auto before = converted.find(spelling_of(id));
                const bool was_pinned = before != converted.end() && before->second.unpinned;
                if (!lifts_pins_everywhere(id.kind)) {
                    moved.unpinned.reset();
                } else if (moved.unpinned && was_pinned) {
                    moved.unpinned = before->second.unpinned;
                    if (moved.origin == Origin::Added) moved.origin = before->second.origin;
                }
                carried.emplace_back(std::move(moved));
            }
        } else {
            carried.push_back(record);
        }
    }
    stack_above_converted_pins(carried);
    since = std::move(carried);
}

UserStore::Upgraded upgrade_counted_words(const UserState &older, std::vector<Record> &since,
                                          const LegacyCatalog &catalog) {
    const int64_t now = catalog.now ? catalog.now() : 0;
    std::vector<Record> upgraded;
    Collected words;
    std::set<std::pair<DictionaryKind, std::string>> pinned;
    std::map<Spelling, std::vector<EntryId>> refiled;
    for (const Record &record : older.records()) {
        if (const auto *phrase = std::get_if<PhraseRecord>(&record)) {
            upgraded.emplace_back(PhraseRecord{phrase->code, phrase->text, phrase->weight, now});
            continue;
        }
        const auto *entry = std::get_if<EntryRecord>(&record);
        if (!entry) {
            upgraded.push_back(record);
            continue;
        }
        if (!complete(catalog)) return {as_they_wait(older), true};
        const Line line{entry->id.key, entry->id.text,
                        std::clamp<int64_t>(entry->weight, 1, std::numeric_limits<int32_t>::max())};
        std::vector<Placed> placed = classify(line, catalog);
        if (placed.empty()) placed.push_back({entry->id, line.count, 0});
        for (const Placed &word : placed) {
            refiled[spelling_of(entry->id)].push_back(word.id);
            if (word.count >= kPinnedCount) pinned.emplace(word.id.kind, word.id.text);
            words.add(word);
        }
    }
    for (Record &record : words.records(catalog)) {
        if (auto *entry = std::get_if<EntryRecord>(&record)) {
            entry->time = now;
            if (counts_unused_by_main(entry->id.kind) && entry->dictionary_weight > 0 &&
                !pinned.count({entry->id.kind, entry->id.text})) {
                entry->weight = entry->dictionary_weight;
            }
        }
        upgraded.push_back(std::move(record));
    }
    carry_over(since, upgraded, refiled);
    return {upgraded, false};
}

} // namespace learning
} // namespace msime
