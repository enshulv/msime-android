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
    bool left_out_before = false;
};

bool has_bopomofo(const std::string &key) {
    const std::u16string units = utf8_to_utf16(key);
    return std::any_of(units.begin(), units.end(), [](char16_t unit) { return unit >= 0x3105 && unit <= 0x312F; });
}

std::vector<Line> parse(std::string_view content, int &bad) {
    std::vector<Line> lines;
    std::map<std::pair<std::string, std::string>, size_t> seen;
    for (const std::string_view raw : split_on(content, '\n')) {
        if (raw.empty() || raw.front() == '#') continue;
        const auto parts = split_on(raw, '\t');
        Line line{std::string(parts[0]), std::string(parts.size() >= 2 ? parts[1] : std::string_view()), 1};
        if (line.key.empty() || line.text.empty() || !is_plain_text(line.key) || !is_plain_text(line.text)) {
            ++bad;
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

bool spelled_in_lower_case(std::string_view key, const std::string &text) {
    return std::all_of(text.begin(), text.end(), is_ascii_letter) && key == to_lower_ascii(text);
}

bool marked_english(const std::string &key, const std::string &text) {
    return !key.empty() && key.front() == '=' && spelled_in_lower_case(std::string_view(key).substr(1), text);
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
    if (marked_english(line.key, line.text)) {
        const std::string key = line.key.substr(1);
        const auto units = catalog.weight(DictionaryKind::English, key, line.text);
        Placed word = placed(DictionaryKind::English, key, units.value_or(0));
        word.left_out_before = !units;
        return {word};
    }
    if (spelled_in_lower_case(line.key, line.text)) {
        if (const auto units = catalog.weight(DictionaryKind::English, line.key, line.text)) {
            return {placed(DictionaryKind::English, line.key, *units)};
        }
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
    if (line.count >= kPinnedCount && spelled_in_lower_case(line.key, line.text)) {
        Placed typed = placed(DictionaryKind::Pinyin, line.key, 0);
        Placed english = placed(DictionaryKind::English, line.key, 0);
        typed.left_out_before = true;
        english.left_out_before = true;
        return {typed, english};
    }
    return {};
}

std::vector<Placed> from_the_old_file(const Line &line, const LegacyCatalog &catalog) {
    std::vector<Placed> placed = classify(line, catalog);
    if (placed.empty()) placed.push_back({{DictionaryKind::Pinyin, line.key, line.text}, line.count, 0, true});
    return placed;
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

std::vector<Record> weighed(std::vector<Placed> words, const LegacyCatalog &catalog, PinOrder pins) {
    std::stable_sort(words.begin(), words.end(), [](const Placed &a, const Placed &b) {
        if (a.count != b.count) return a.count > b.count;
        return a.id.text < b.id.text;
    });

    std::vector<Record> records;
    std::vector<const Placed *> pinned;
    std::map<Reading, int64_t> top;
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
        EntryRecord record = entry(word, weight);
        if (word.id.kind == DictionaryKind::Zhuyin && word.dictionary_units > 0 && utf8_char_count(word.id.text) == 1) {
            record.sentence = SentenceWeight::from_dictionary();
        }
        records.emplace_back(std::move(record));
        int64_t &highest = top[{word.id.kind, word.id.key}];
        highest = std::max(highest, weight);
    }
    std::map<Reading, int64_t> ranked;
    for (auto it = pinned.rbegin(); it != pinned.rend(); ++it) {
        const Placed &word = **it;
        if (lifts_pins_everywhere(word.id.kind)) {
            int64_t place = word.dictionary_units + 1;
            if (pins == PinOrder::Count) {
                int64_t &highest = ranked[{word.id.kind, word.id.key}];
                highest = std::max(highest + 1, place);
                place = highest;
            }
            const int64_t above_everything = static_cast<int64_t>(kHighestUnits) + place;
            EntryRecord record = entry(word, above_everything * kWeightUnit);
            record.sentence = SentenceWeight::before_pin(
                (word.dictionary_units > 0 ? word.dictionary_units : kAddedUnits) * kWeightUnit);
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

    std::vector<Record> records(const LegacyCatalog &catalog, PinOrder pins = PinOrder::DictionaryWeight) {
        return weighed(std::move(words_), catalog, pins);
    }

  private:
    std::vector<Placed> words_;
    std::map<std::pair<Reading, std::string>, size_t> seen_;
};

bool counts_unused_by_main(DictionaryKind kind) {
    return kind == DictionaryKind::Wubi86 || kind == DictionaryKind::Wubi98 || kind == DictionaryKind::WubiNewCentury ||
           kind == DictionaryKind::English;
}

std::vector<EntryRecord> counted_entries(const UserState &state) {
    std::vector<EntryRecord> found;
    for (const auto &item : state.entries()) {
        if (item.second.counted) found.push_back(item.second);
    }
    return found;
}

Record under(const Record &taking_out, const EntryId &id) {
    if (const auto *deletion = std::get_if<DeleteRecord>(&taking_out)) return DeleteRecord{id, deletion->time};
    return RemoveRecord{id};
}

void show_pins_while_waiting(UserState &state) {
    int64_t pins = 0;
    for (EntryRecord entry : counted_entries(state)) {
        if (entry.weight < kPinnedCount || !lifts_pins_everywhere(entry.id.kind)) continue;
        entry.weight = (kPinWhileWaitingUnits + ++pins) * kWeightUnit;
        entry.sentence = SentenceWeight::before_pin(kAddedUnits * kWeightUnit);
        state.apply(entry);
    }
}

} // namespace

LegacyWords read_legacy_words(std::string_view content, const UserState &state, const LegacyCatalog &catalog,
                              PinOrder pins) {
    LegacyWords legacy;
    Collected words;
    for (const Line &line : parse(content, legacy.unimported_lines)) {
        const std::vector<Placed> placed =
            pins == PinOrder::Count ? classify(line, catalog) : from_the_old_file(line, catalog);
        if (placed.empty()) ++legacy.unimported_lines;
        for (const Placed &word : placed) {
            if (!state.entry(word.id) && !state.deleted(word.id)) words.add(word);
        }
    }
    legacy.records = words.records(catalog, pins);
    return legacy;
}

std::vector<Record> recover_legacy_words(std::string_view content, const UserState &state,
                                         const LegacyCatalog &catalog) {
    int unimported = 0;
    Collected words;
    for (const Line &line : parse(content, unimported)) {
        for (const Placed &word : from_the_old_file(line, catalog)) {
            if (word.left_out_before && !state.entry(word.id) && !state.deleted(word.id)) words.add(word);
        }
    }
    std::vector<Record> records = words.records(catalog);
    for (const auto &item : state.entries()) {
        const EntryRecord &entry = item.second;
        if (entry.counted || entry.id.kind != DictionaryKind::Pinyin || !marked_english(entry.id.key, entry.id.text))
            continue;
        EntryRecord moved = entry;
        moved.id = {DictionaryKind::English, entry.id.key.substr(1), entry.id.text};
        records.emplace_back(RemoveRecord{entry.id});
        if (!state.entry(moved.id) && !state.deleted(moved.id)) records.emplace_back(std::move(moved));
    }
    return records;
}

bool complete(const LegacyCatalog &catalog) {
    return catalog.weight && (!catalog.tables_complete || catalog.tables_complete());
}

bool upgrade_counted_words(UserState &state, const OlderWords &older, const LegacyCatalog &catalog) {
    std::vector<EntryRecord> counted = counted_entries(state);
    for (const auto &item : older.overtaken) counted.push_back(item.second);
    if (!counted.empty() && !complete(catalog)) {
        show_pins_while_waiting(state);
        return false;
    }
    const int64_t now = catalog.now ? catalog.now() : 0;
    Collected words;
    std::set<std::pair<DictionaryKind, std::string>> pinned;
    std::map<EntryId, Record> taken_out;
    for (const EntryRecord &entry : counted) {
        const Line line{entry.id.key, entry.id.text,
                        std::clamp<int64_t>(entry.weight, 1, std::numeric_limits<int32_t>::max())};
        std::vector<Placed> placed = classify(line, catalog);
        if (placed.empty()) placed.push_back({entry.id, line.count, 0});
        const auto gone = older.taken_out.find(entry.id);
        for (const Placed &word : placed) {
            if (gone != older.taken_out.end()) taken_out.emplace(word.id, under(gone->second, word.id));
            if (word.count >= kPinnedCount) pinned.emplace(word.id.kind, word.id.text);
            words.add(word);
        }
    }
    for (const EntryRecord &entry : counted_entries(state)) state.drop_entry(entry.id);
    for (const auto &item : taken_out) {
        if (state.entry(item.first) || state.deleted(item.first) || older.removed_since.count(item.first)) continue;
        state.apply(item.second);
    }
    for (Record &record : words.records(catalog, PinOrder::DictionaryWeight)) {
        auto &entry = std::get<EntryRecord>(record);
        if (state.entry(entry.id) || state.deleted(entry.id) || older.removed_since.count(entry.id) ||
            taken_out.count(entry.id))
            continue;
        entry.time = now;
        if (counts_unused_by_main(entry.id.kind) && entry.dictionary_weight > 0 &&
            !pinned.count({entry.id.kind, entry.id.text})) {
            entry.weight = entry.dictionary_weight;
        }
        state.apply(entry);
    }
    std::vector<PhraseRecord> undated;
    for (const auto &item : state.phrases()) {
        if (item.second.time == 0) undated.push_back(item.second);
    }
    for (PhraseRecord &phrase : undated) {
        phrase.time = now;
        state.apply(phrase);
    }
    return true;
}

} // namespace learning
} // namespace msime
