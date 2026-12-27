#include "learning/latin_reading.h"

#include "msime/syllables.h"
#include "msime/utf8.h"

#include <algorithm>
#include <map>
#include <set>

namespace msime {
namespace learning {

namespace {

constexpr size_t kLongestWord = 32;
constexpr size_t kLongestSyllable = 6;
constexpr int kDefaultWeight = 10;
constexpr int kHighestWeight = 1000;

bool is_letter(char32_t ch) {
    return ch < 0x80 && is_ascii_letter(static_cast<char>(ch));
}

bool is_hanzi(char32_t ch) {
    return ch >= 0x4E00 && ch <= 0x9FFF;
}

bool is_latin_word(const std::u32string &word) {
    if (word.size() > kLongestWord) return false;
    if (!std::all_of(word.begin(), word.end(), [](char32_t c) { return is_letter(c) || is_hanzi(c); })) return false;
    return std::any_of(word.begin(), word.end(), is_letter) && std::any_of(word.begin(), word.end(), is_hanzi);
}

char plain(char32_t ch) {
    static const std::pair<std::u32string_view, char> kToned[] = {
        {U"āáǎàĀÁǍÀ", 'a'}, {U"ēéěèĒÉĚÈ", 'e'},   {U"īíǐìĪÍǏÌ", 'i'}, {U"ōóǒòŌÓǑÒ", 'o'},
        {U"ūúǔùŪÚǓÙ", 'u'}, {U"üǖǘǚǜÜǕǗǙǛ", 'v'}, {U"ńňǹ", 'n'},      {U"ḿ", 'm'},
    };
    if (is_letter(ch)) return to_lower_ascii(std::string(1, static_cast<char>(ch))).front();
    for (const auto &[variants, base] : kToned) {
        if (variants.find(ch) != std::u32string_view::npos) return base;
    }
    return 0;
}

struct Spelling {
    std::string letters;
    std::set<size_t> boundaries;
    bool readable = true;
};

Spelling normalize(const std::string &typed) {
    Spelling out;
    for (const char32_t ch : utf8_to_utf32(typed)) {
        if (ch == U'\'' || ch == U' ' || (ch >= U'0' && ch <= U'9')) {
            out.boundaries.insert(out.letters.size());
        } else if (const char base = plain(ch)) {
            out.letters.push_back(base);
        } else {
            out.readable = false;
        }
    }
    return out;
}

struct Alignment {
    const std::u32string &word;
    const Spelling &spelling;

    bool crosses_boundary(size_t from, size_t length) const {
        const auto next = spelling.boundaries.upper_bound(from);
        return next != spelling.boundaries.end() && *next < from + length;
    }

    bool fits(size_t character, size_t at, size_t length) const {
        if (at + length > spelling.letters.size() || crosses_boundary(at, length)) return false;
        const bool letter = is_letter(word[character]);
        if (letter && length != 1) return false;
        const std::string piece = spelling.letters.substr(at, length);
        return letter ? piece[0] == plain(word[character]) : is_complete_syllable(piece);
    }

    LatinReading solve() const {
        const size_t letters = spelling.letters.size();
        std::vector<std::vector<int>> ways(word.size() + 1, std::vector<int>(letters + 1, 0));
        ways[word.size()][letters] = 1;
        for (size_t character = word.size(); character-- > 0;) {
            for (size_t at = 0; at <= letters; ++at) {
                for (size_t length = 1; length <= kLongestSyllable && ways[character][at] < 2; ++length) {
                    if (fits(character, at, length)) ways[character][at] += ways[character + 1][at + length];
                }
            }
        }
        if (ways[0][0] == 0) return {LatinError::Mismatch, {}};
        if (ways[0][0] > 1) return {LatinError::Ambiguous, {}};
        std::vector<std::string> units;
        for (size_t character = 0, at = 0; character < word.size(); ++character) {
            size_t length = 1;
            while (!fits(character, at, length) || ways[character + 1][at + length] == 0) ++length;
            units.push_back(spelling.letters.substr(at, length));
            at += length;
        }
        return {LatinError::None, join_key(units)};
    }
};

std::string_view trimmed(std::string_view text) {
    while (!text.empty() && (text.back() == '\r' || text.back() == ' ')) text.remove_suffix(1);
    while (!text.empty() && text.front() == ' ') text.remove_prefix(1);
    return text;
}

std::optional<long long> as_number(std::string_view text) {
    if (text.empty() || text.size() > 18) return std::nullopt;
    long long value = 0;
    for (const char ch : text) {
        if (ch < '0' || ch > '9') return std::nullopt;
        value = value * 10 + (ch - '0');
    }
    return value;
}

} // namespace

LatinReading read_latin_word(const std::string &word, const std::string &typed) {
    const std::u32string characters = utf8_to_utf32(word);
    if (!is_latin_word(characters)) return {LatinError::BadWord, {}};
    if (typed.size() > kLongestReading) return {LatinError::Mismatch, {}};
    const Spelling spelling = normalize(typed);
    if (!spelling.readable) return {LatinError::Mismatch, {}};
    return Alignment{characters, spelling}.solve();
}

LatinReading annotate_latin_word(const std::string &word, const HanziReading &reading_of) {
    const std::u32string characters = utf8_to_utf32(word);
    if (!is_latin_word(characters)) return {LatinError::BadWord, {}};
    std::string typed;
    for (size_t at = 0; at < characters.size();) {
        if (is_letter(characters[at])) {
            typed += std::string(1, static_cast<char>(characters[at++])) + ' ';
            continue;
        }
        size_t end = at;
        while (end < characters.size() && is_hanzi(characters[end])) ++end;
        const std::string reading = reading_of(utf32_to_utf8(characters.substr(at, end - at)));
        if (reading.empty()) return {LatinError::NoReading, {}};
        typed += reading + ' ';
        at = end;
    }
    return read_latin_word(word, typed);
}

std::vector<LatinImportLine> parse_latin_import(std::string_view content) {
    std::vector<LatinImportLine> out;
    bool in_header = false;
    size_t number = 0;
    while (!content.empty()) {
        const size_t end = content.find('\n');
        const std::string_view line = trimmed(content.substr(0, end));
        content.remove_prefix(end == std::string_view::npos ? content.size() : end + 1);
        ++number;
        if (line == "---" || line == "...") {
            in_header = line == "---";
            continue;
        }
        if (in_header || line.empty() || line.front() == '#') continue;
        LatinImportLine parsed;
        parsed.number = number;
        std::vector<std::string> fields = split(std::string(line), '\t');
        fields.resize(3);
        parsed.word = std::string(trimmed(fields[0]));
        parsed.reading = std::string(trimmed(fields[1]));
        parsed.weight = as_number(trimmed(fields[2]));
        out.push_back(std::move(parsed));
    }
    return out;
}

std::vector<int> ranked_weights(const std::vector<std::optional<long long>> &frequencies) {
    std::map<long long, size_t> ranks;
    for (const auto &frequency : frequencies) {
        if (frequency) ranks[*frequency] = 0;
    }
    size_t rank = 0;
    for (auto &entry : ranks) entry.second = rank++;
    std::vector<int> out;
    out.reserve(frequencies.size());
    for (const auto &frequency : frequencies) {
        if (!frequency || ranks.size() < 2) {
            out.push_back(kDefaultWeight);
            continue;
        }
        const size_t span = static_cast<size_t>(kHighestWeight - kDefaultWeight);
        out.push_back(kDefaultWeight + static_cast<int>(span * ranks[*frequency] / (ranks.size() - 1)));
    }
    return out;
}

std::string export_latin_line(const std::string &word, const std::string &reading, long long weight) {
    return word + '\t' + reading + '\t' + std::to_string(weight) + '\n';
}

} // namespace learning
} // namespace msime
