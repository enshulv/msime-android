#include "learning/transfer.h"

#include "learning/latin_reading.h"

#include "msime/kana.h"
#include "msime/syllables.h"
#include "msime/utf8.h"

#include <algorithm>
#include <cstdint>
#include <limits>

namespace msime {
namespace learning {

namespace {

constexpr size_t kMinColumns = 2;
constexpr size_t kMaxColumns = 3;
constexpr size_t kMaxPhraseUnits = 4096;
constexpr size_t kMaxWubiCode = 4;
constexpr size_t kMaxReadingCuts = 64;
constexpr std::string_view kByteOrderMark = "\xEF\xBB\xBF";

size_t han_count(const std::string &word) {
    const std::u32string characters = utf8_to_utf32(word);
    return static_cast<size_t>(std::count_if(characters.begin(), characters.end(), is_han));
}

bool has_ascii_letter(const std::string &text) {
    return std::any_of(text.begin(), text.end(), is_ascii_letter);
}

std::vector<std::string> reading_chunks(const std::string &typed) {
    std::vector<std::string> chunks(1);
    for (const char ch : to_lower_ascii(typed)) {
        if (ch != '\'' && ch != ' ') {
            chunks.back().push_back(ch);
        } else if (!chunks.back().empty()) {
            chunks.emplace_back();
        }
    }
    if (chunks.back().empty()) chunks.pop_back();
    return chunks;
}

struct Cuts {
    std::vector<Segments> matching;
    size_t fewest = 0;
};

Cuts cut_chunks(const std::vector<std::string> &chunks, std::optional<size_t> wanted) {
    std::vector<Segments> joined(1);
    size_t fewest = 0;
    for (const std::string &chunk : chunks) {
        const bool marked = chunks.size() > 1 && is_complete_syllable(chunk);
        const std::vector<Segments> cuts =
            marked ? std::vector<Segments>{{chunk}}
                   : enumerate_complete_segmentations(build_syllable_graph(chunk), kMaxReadingCuts);
        if (cuts.empty()) return {};
        size_t shortest = cuts.front().size();
        for (const Segments &cut : cuts) shortest = std::min(shortest, cut.size());
        fewest += shortest;
        std::vector<Segments> next;
        for (const Segments &head : joined) {
            for (const Segments &cut : cuts) {
                if (next.size() >= kMaxReadingCuts || (wanted && head.size() + cut.size() > *wanted)) continue;
                Segments both = head;
                both.insert(both.end(), cut.begin(), cut.end());
                next.push_back(std::move(both));
            }
        }
        joined = std::move(next);
    }
    Cuts result;
    result.fewest = fewest;
    for (Segments &cut : joined) {
        if (!cut.empty() && (!wanted || cut.size() == *wanted)) result.matching.push_back(std::move(cut));
    }
    return result;
}

EntryError read_weight(const std::string &text, std::optional<int64_t> &weight, bool negatable = false) {
    const bool negative = negatable && !text.empty() && text.front() == '-';
    const std::string_view digits = std::string_view(text).substr(negative ? 1 : 0);
    if (digits.empty() || !std::all_of(digits.begin(), digits.end(), is_ascii_digit))
        return EntryError::WeightNotNumber;
    const int64_t largest = int64_t{std::numeric_limits<int32_t>::max()} + (negative ? 1 : 0);
    int64_t value = 0;
    for (const char digit : digits) {
        value = value * 10 + (digit - '0');
        if (value > largest) return EntryError::WeightTooLarge;
    }
    weight = negative ? -value : value;
    return EntryError::None;
}

std::string with_newlines(const std::string &text) {
    std::string out;
    for (size_t i = 0; i < text.size(); ++i) {
        if (text[i] != '\r') {
            out.push_back(text[i]);
            continue;
        }
        out.push_back('\n');
        if (i + 1 < text.size() && text[i + 1] == '\n') ++i;
    }
    return out;
}

std::string unescaped(const std::string &text) {
    std::string out;
    for (size_t i = 0; i < text.size(); ++i) {
        const char next = i + 1 < text.size() ? text[i + 1] : '\0';
        if (text[i] != '\\' || (next != 'n' && next != 't' && next != '\\')) {
            out.push_back(text[i]);
            continue;
        }
        out.push_back(next == 'n' ? '\n' : next == 't' ? '\t' : '\\');
        ++i;
    }
    return out;
}

std::string escaped(const std::string &text) {
    std::string out;
    for (const char ch : with_newlines(text)) {
        if (ch == '\\')
            out += "\\\\";
        else if (ch == '\n')
            out += "\\n";
        else if (ch == '\t')
            out += "\\t";
        else
            out.push_back(ch);
    }
    return out;
}

std::string on_one_line(std::string text) {
    std::replace_if(text.begin(), text.end(), [](char ch) { return ch == '\t' || ch == '\r' || ch == '\n'; }, ' ');
    return text;
}

constexpr size_t kShownLineLength = 80;

bool old_android_order(const std::string &first, const std::string &second) {
    const bool reading_first =
        std::all_of(first.begin(), first.end(), [](char ch) { return (ch >= 'a' && ch <= 'z') || ch == '\''; });
    return reading_first && han_count(second) > 0;
}

EntryError read_latin_row(const std::vector<std::string> &columns, ImportRow &row) {
    if (columns.size() > kMaxColumns) return EntryError::Format;
    if (columns[0].empty()) return EntryError::EmptyField;
    row.word = columns[0];
    row.letters = true;
    if (columns.size() >= kMinColumns) row.key = columns[1];
    if (!(is_plain_text(row.word) && is_plain_text(row.key))) return EntryError::Format;
    if (columns.size() < kMaxColumns || columns[2].empty()) return EntryError::None;
    return read_weight(columns[2], row.weight);
}

EntryError read_row(ImportTab tab, std::vector<std::string> columns, ImportRow &row) {
    if (tab == ImportTab::Latin) return read_latin_row(columns, row);
    if (columns.size() < kMinColumns || columns.size() > kMaxColumns) return EntryError::Format;
    const bool english = tab == ImportTab::English;
    const bool phrases = tab == ImportTab::Phrases;
    const bool coded = tab == ImportTab::Pinyin || tab == ImportTab::Wubi;
    if (!phrases && (columns[0].empty() || columns[1].empty())) {
        return english ? EntryError::English : EntryError::EmptyField;
    }
    if (coded && old_android_order(columns[0], columns[1])) std::swap(columns[0], columns[1]);
    if (!phrases && !(is_plain_text(columns[0]) && is_plain_text(columns[1]))) return EntryError::Format;
    const std::string weight = columns.size() == kMaxColumns ? columns[2] : std::string();
    if (!weight.empty() && !(coded && weight.find('=') != std::string::npos)) {
        const EntryError error = read_weight(weight, row.weight, phrases);
        if (error != EntryError::None) return error;
    }
    switch (tab) {
    case ImportTab::Pinyin: {
        row.word = columns[0];
        row.letters = has_ascii_letter(row.word);
        if (row.letters) {
            row.key = columns[1];
            return EntryError::None;
        }
        const PinyinReading reading = read_pinyin(row.word, columns[1]);
        row.key = reading.key;
        return reading.error;
    }
    case ImportTab::Wubi: row.word = columns[0]; return read_wubi_code(columns[1], row.key);
    case ImportTab::English: row.word = columns[1]; return read_english_word(columns[0], row.key);
    case ImportTab::Japanese: {
        row.word = columns[0];
        const auto reading = hiragana_reading(columns[1]);
        row.key = reading.value_or("");
        return reading ? EntryError::None : EntryError::JapaneseReading;
    }
    case ImportTab::Phrases: {
        PhraseBody phrase = read_phrase(columns[0], unescaped(columns[1]));
        row.word = std::move(phrase.text);
        row.key = std::move(phrase.code);
        return phrase.error;
    }
    case ImportTab::Latin: break;
    }
    return EntryError::Format;
}

std::optional<std::vector<std::string>> blank_separated(const std::string &line) {
    std::vector<std::string> fields;
    size_t i = 0;
    const auto blank = [](char ch) { return ch == ' ' || ch == '\t'; };
    while (i < line.size()) {
        if (blank(line[i])) {
            ++i;
            continue;
        }
        std::string field;
        if (line[i] != '"') {
            while (i < line.size() && !blank(line[i])) field.push_back(line[i++]);
        } else {
            for (++i; i < line.size() && line[i] != '"'; ++i) {
                if (line[i] != '\\' || i + 1 == line.size()) {
                    field.push_back(line[i]);
                    continue;
                }
                const char next = line[++i];
                field.push_back(next == 'n' ? '\n' : next == 't' ? '\t' : next);
            }
            if (i == line.size()) return std::nullopt;
            ++i;
        }
        fields.push_back(std::move(field));
    }
    return fields;
}

EntryError read_seed_row(const std::string &line, ImportRow &row) {
    std::vector<std::string> fields = split(line, '\t');
    if (fields.size() < kMinColumns || line.front() == '"') {
        auto blanks = blank_separated(line);
        if (!blanks) return EntryError::Format;
        fields = std::move(*blanks);
    }
    if (fields.empty() || fields.size() > kMaxColumns || fields[0].empty()) return EntryError::Format;
    row.word = fields[0];
    row.letters = has_ascii_letter(row.word);
    const bool weighted_pair = fields.size() == kMinColumns && !fields[1].empty() &&
                               std::all_of(fields[1].begin(), fields[1].end(), is_ascii_digit);
    if (fields.size() >= kMinColumns && !weighted_pair) row.key = fields[1];
    std::string weight;
    if (weighted_pair) weight = fields[1];
    if (fields.size() == kMaxColumns) weight = fields[2];
    return weight.empty() ? EntryError::None : read_weight(weight, row.weight);
}

template <class Take> void for_each_line(std::string_view content, bool comments, const Take &take) {
    if (content.substr(0, kByteOrderMark.size()) == kByteOrderMark) content.remove_prefix(kByteOrderMark.size());
    bool header = false;
    size_t number = 0;
    while (!content.empty()) {
        const size_t end = content.find('\n');
        std::string line(content.substr(0, end));
        content.remove_prefix(end == std::string_view::npos ? content.size() : end + 1);
        ++number;
        if (!line.empty() && line.back() == '\r') line.pop_back();
        if (line.empty()) continue;
        if (comments) {
            if (header) {
                header = line != "...";
                continue;
            }
            header = line == "---";
            if (header || line.front() == '#') continue;
        }
        if (!take(number, line)) return;
    }
}

template <class Read> ImportFile read_file(std::string_view content, bool comments, const Read &read) {
    ImportFile file;
    for_each_line(content, comments, [&](size_t number, const std::string &line) {
        ImportRow row;
        row.line = number;
        row.raw = line;
        const EntryError error = read(line, row);
        if (error == EntryError::None) {
            file.rows.push_back(std::move(row));
        } else {
            file.failures.push_back({number, line, error});
        }
        return true;
    });
    return file;
}

} // namespace

std::string clipped_line(const std::string &line) {
    const std::u32string characters = utf8_to_utf32(line.substr(0, 4 * (kShownLineLength + 1)));
    if (characters.size() <= kShownLineLength) return line;
    return utf32_to_utf8(characters.substr(0, kShownLineLength));
}

PinyinReading read_pinyin(const std::string &word, const std::string &typed) {
    PinyinReading result;
    result.characters = han_count(word);
    if (typed.size() > kLongestReading) {
        result.error = EntryError::IncompletePinyin;
        return result;
    }
    const Cuts cuts = cut_chunks(reading_chunks(typed), result.characters);
    result.syllables = cuts.fewest;
    if (cuts.fewest == 0) {
        result.error = EntryError::IncompletePinyin;
    } else if (cuts.matching.empty()) {
        result.error = EntryError::SyllableCount;
    } else {
        result.key = canonical_key(join_key(cuts.matching.front()));
    }
    return result;
}

EntryError read_query_keys(const std::string &typed, std::set<std::string> &keys) {
    for (const Segments &cut : cut_chunks(reading_chunks(typed), std::nullopt).matching) {
        keys.insert(canonical_key(join_key(cut)));
    }
    return keys.empty() ? EntryError::IncompletePinyin : EntryError::None;
}

EntryError read_wubi_code(const std::string &typed, std::string &code) {
    if (typed.empty() || typed.size() > kMaxWubiCode || !std::all_of(typed.begin(), typed.end(), is_ascii_letter)) {
        return EntryError::WubiCode;
    }
    code = to_lower_ascii(typed);
    return EntryError::None;
}

EntryError read_english_word(const std::string &typed, std::string &word) {
    const bool spelled = !typed.empty() && std::all_of(typed.begin(), typed.end(), [](char ch) {
        return is_ascii_letter(ch) || ch == '-' || ch == '\'';
    });
    if (!spelled) return EntryError::English;
    word = to_lower_ascii(typed);
    return EntryError::None;
}

PhraseBody read_phrase(const std::string &code, const std::string &body) {
    PhraseBody result;
    result.code = to_lower_ascii(code);
    result.text = with_newlines(body);
    const bool coded = !code.empty() && std::all_of(code.begin(), code.end(), is_ascii_letter);
    if (!coded || result.text.find_first_not_of(" \t\n") == std::string::npos) {
        result.error = EntryError::Phrase;
    } else if (utf8_to_utf16(result.text).size() > kMaxPhraseUnits) {
        result.error = EntryError::PhraseTooLong;
    }
    return result;
}

ImportFile parse_import(ImportTab tab, std::string_view content) {
    return read_file(content, tab != ImportTab::Phrases,
                     [tab](const std::string &line, ImportRow &row) { return read_row(tab, split(line, '\t'), row); });
}

ImportFile parse_seed(std::string_view content) {
    return read_file(content, true, read_seed_row);
}

void read_seed(std::string_view content, const std::function<bool(const ImportRow &row, EntryError error)> &take) {
    for_each_line(content, true, [&](size_t number, const std::string &line) {
        ImportRow row;
        row.line = number;
        row.raw = line;
        const EntryError error = read_seed_row(line, row);
        return take(row, error);
    });
}

std::string export_line(const std::string &first, const std::string &second, int64_t weight) {
    return on_one_line(first) + '\t' + on_one_line(second) + '\t' + std::to_string(weight) + '\n';
}

std::string export_phrase_line(const std::string &code, const std::string &body, int64_t weight) {
    return on_one_line(code) + '\t' + escaped(body) + '\t' + std::to_string(weight) + '\n';
}

} // namespace learning
} // namespace msime
