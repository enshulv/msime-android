#include "learning/seed_import.h"

#include "learning/latin_reading.h"
#include "msime/utf8.h"

namespace msime {
namespace learning {

namespace {

struct Placement {
    EntryError error = EntryError::None;
    DictionaryKind kind = DictionaryKind::Pinyin;
    std::string key;
};

Placement letter_word(const ImportRow &row, const PinyinReadings &readings) {
    LatinReading reading{LatinError::Mismatch, {}};
    if (!row.key.empty()) reading = read_latin_word(row.word, row.key);
    if (reading.error != LatinError::None) {
        reading = annotate_latin_word(
            row.word, [&](const std::string &hanzi) { return annotate_pinyin(hanzi, readings).value_or(""); });
    }
    const EntryError error = reading.error == LatinError::None ? EntryError::None : EntryError::IncompletePinyin;
    return {error, DictionaryKind::Latin, reading.stored};
}

Placement pinyin_word(const ImportRow &row, const PinyinReadings &readings) {
    if (!row.key.empty()) {
        const PinyinReading given = read_pinyin(row.word, row.key);
        if (given.error == EntryError::None) return {EntryError::None, DictionaryKind::Pinyin, given.key};
    }
    if (!is_han_only(row.word)) return {EntryError::NotHanOnly, DictionaryKind::Pinyin, {}};
    const auto key = annotate_pinyin(row.word, readings);
    if (!key) return {EntryError::UnknownHan, DictionaryKind::Pinyin, {}};
    return {EntryError::None, DictionaryKind::Pinyin, *key};
}

} // namespace

void SeedImport::reject(size_t line, const std::string &raw, EntryError error) {
    ++result_.failed;
    if (result_.failures.size() < kListedSeedFailures) result_.failures.push_back({line, clipped_line(raw), error});
}

void SeedImport::add(const ImportRow &row) {
    frequencies_.emplace_back(row.weight ? std::optional<long long>(*row.weight) : std::nullopt);
    if (!is_plain_text(row.word)) return reject(row.line, row.raw, EntryError::Format);
    if (utf8_char_count(row.word) > kLongestSeedWord) return reject(row.line, row.raw, EntryError::TooLong);
    const Placement placed = row.letters ? letter_word(row, lookups_.readings) : pinyin_word(row, lookups_.readings);
    if (placed.error != EntryError::None) return reject(row.line, row.raw, placed.error);
    if (!seen_.insert({placed.key, row.word}).second || lookups_.taken(placed.kind, placed.key, row.word)) {
        ++result_.skipped;
        return;
    }
    accepted_.push_back({{placed.kind, placed.key, row.word, 0, false, {}}, frequencies_.size() - 1});
}

SeedImportResult SeedImport::finish() {
    const std::vector<int> ranked = ranked_weights(frequencies_);
    result_.words.reserve(accepted_.size());
    for (Accepted &each : accepted_) {
        each.word.weight = ranked[each.frequency];
        result_.words.push_back(std::move(each.word));
    }
    accepted_.clear();
    return std::move(result_);
}

} // namespace learning
} // namespace msime
