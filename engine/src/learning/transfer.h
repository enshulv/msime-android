#pragma once

#include <cstddef>
#include <cstdint>
#include <functional>
#include <optional>
#include <set>
#include <string>
#include <string_view>
#include <vector>

namespace msime {
namespace learning {

enum class ImportTab { Pinyin, Wubi, English, Phrases, Japanese, Latin };

enum class EntryError {
    None,
    Format,
    EmptyField,
    WeightNotNumber,
    WeightTooLarge,
    IncompletePinyin,
    SyllableCount,
    WubiCode,
    English,
    Phrase,
    PhraseTooLong,
    Exists,
    ChangedExists,
    Missing,
    ReadOnly,
    WriteFailed,
    NotHanOnly,
    UnknownHan,
    WubiCodeMissing,
    JapaneseReading,
    TooLong,
    LettersWord,
    LettersReading,
    LettersAmbiguous,
};

struct ImportRow {
    size_t line = 0;
    std::string raw;
    std::string word;
    std::string key;
    std::optional<int64_t> weight;
    bool letters = false;
};

struct ImportFailure {
    size_t line = 0;
    std::string raw;
    EntryError error = EntryError::None;
};

struct ImportFile {
    std::vector<ImportRow> rows;
    std::vector<ImportFailure> failures;
};

struct PinyinReading {
    EntryError error = EntryError::None;
    std::string key;
    size_t characters = 0;
    size_t syllables = 0;
};

struct PhraseBody {
    EntryError error = EntryError::None;
    std::string code;
    std::string text;
};

std::string clipped_line(const std::string &line);
PinyinReading read_pinyin(const std::string &word, const std::string &typed);
EntryError read_query_keys(const std::string &typed, std::set<std::string> &keys);
EntryError read_wubi_code(const std::string &typed, std::string &code);
EntryError read_english_word(const std::string &typed, std::string &word);
PhraseBody read_phrase(const std::string &code, const std::string &body);

ImportFile parse_import(ImportTab tab, std::string_view content);
ImportFile parse_seed(std::string_view content);
void read_seed(std::string_view content, const std::function<bool(const ImportRow &row, EntryError error)> &take);

std::string export_line(const std::string &first, const std::string &second, int64_t weight);
std::string export_phrase_line(const std::string &code, const std::string &body, int64_t weight);

} // namespace learning
} // namespace msime
