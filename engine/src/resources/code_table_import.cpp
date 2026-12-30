/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
#include "msime/resources/code_table_import.h"

#include "msime/utf8.h"
#include "resources/packed_writer.h"

#include <algorithm>
#include <cstdio>
#include <fstream>
#include <string_view>
#include <unordered_set>

#include <sys/stat.h>

namespace msime::resources {

namespace {

constexpr size_t kCodeLength = 4;
constexpr size_t kLongestWord = 96;
constexpr size_t kLayoutVotes = 4000;
constexpr size_t kReportedLines = 5;
constexpr uint64_t kHighestFrequency = 1000000000000000000u;

enum class Layout { kWordFirst, kCodeFirst };

bool is_code(std::string_view field) {
    return !field.empty() && field.size() <= kCodeLength && std::all_of(field.begin(), field.end(), is_ascii_letter);
}

bool is_number(std::string_view field) {
    return !field.empty() && std::all_of(field.begin(), field.end(), is_ascii_digit);
}

uint64_t number(std::string_view field) {
    uint64_t value = 0;
    for (char ch : field) value = std::min(kHighestFrequency, value * 10 + static_cast<uint64_t>(ch - '0'));
    return value;
}

bool is_word(std::string_view field) {
    return !field.empty() && field.size() <= kLongestWord && is_plain_text(field);
}

bool is_utf8(std::string_view text) {
    size_t pos = 0;
    while (pos < text.size()) {
        const size_t start = pos;
        const uint32_t cp = utf8_next(text, pos);
        const size_t length = cp < 0x80 ? 1 : cp < 0x800 ? 2 : cp < 0x10000 ? 3 : 4;
        if (pos - start != length || cp > 0x10FFFF || (cp >= 0xD800 && cp <= 0xDFFF) || cp == 0) return false;
    }
    return true;
}

std::string_view trimmed(std::string_view text) {
    const size_t first = text.find_first_not_of(" \r");
    if (first == std::string_view::npos) return {};
    return text.substr(first, text.find_last_not_of(" \r") - first + 1);
}

std::vector<std::string_view> fields_of(std::string_view line) {
    const bool tabbed = line.find('\t') != std::string_view::npos;
    const char separator = tabbed ? '\t' : ' ';
    std::vector<std::string_view> fields;
    for (size_t start = 0; start <= line.size();) {
        const size_t end = std::min(line.find(separator, start), line.size());
        const std::string_view field = trimmed(line.substr(start, end - start));
        if (!field.empty()) fields.push_back(field);
        start = end + 1;
    }
    return fields;
}

template <class Visit> TableProblem each_line(const std::string &source, Visit visit) {
    std::ifstream in(source, std::ios::binary);
    if (!in) return TableProblem::kUnreadable;
    std::string line;
    bool in_header = false;
    bool data_seen = false;
    for (size_t number = 1; std::getline(in, line); ++number) {
        std::string_view text = line;
        if (number == 1 && text.substr(0, 3) == "\xEF\xBB\xBF") text.remove_prefix(3);
        if (!is_utf8(text)) return TableProblem::kNotUtf8;
        const std::string_view content = trimmed(text);
        if (in_header) {
            in_header = content != "...";
            continue;
        }
        if (content.empty() || content.front() == '#') continue;
        if (!data_seen && content == "---") {
            in_header = true;
            continue;
        }
        data_seen = true;
        if (!visit(number, content)) break;
    }
    return in.bad() ? TableProblem::kUnreadable : TableProblem::kNone;
}

struct Row {
    char code[kCodeLength];
    uint32_t text;
    uint32_t length;
    uint64_t frequency;
};

class Rows {
  public:
    explicit Rows(size_t limit) : limit_(limit) {}

    bool add(std::string_view code, std::string_view word, uint64_t frequency) {
        if (rows_.size() >= limit_) {
            full_ = true;
            return false;
        }
        Row row{{}, static_cast<uint32_t>(arena_.size()), static_cast<uint32_t>(word.size()), frequency};
        for (size_t i = 0; i < code.size(); ++i) {
            row.code[i] = static_cast<char>(code[i] >= 'A' && code[i] <= 'Z' ? code[i] - 'A' + 'a' : code[i]);
        }
        rows_.push_back(row);
        arena_.append(word);
        return true;
    }

    bool full() const { return full_; }
    size_t size() const { return rows_.size(); }

    std::vector<PackedRow> ranked(size_t &duplicates) {
        std::stable_sort(rows_.begin(), rows_.end(), [](const Row &a, const Row &b) {
            const int order = std::char_traits<char>::compare(a.code, b.code, kCodeLength);
            return order != 0 ? order < 0 : a.frequency > b.frequency;
        });
        std::vector<PackedRow> ranked;
        ranked.reserve(rows_.size());
        std::unordered_set<std::string_view> words;
        for (size_t first = 0; first < rows_.size();) {
            const std::string_view code = code_of(rows_[first]);
            const size_t start = ranked.size();
            words.clear();
            size_t next = first;
            for (; next < rows_.size() && code_of(rows_[next]) == code; ++next) {
                const std::string_view word(arena_.data() + rows_[next].text, rows_[next].length);
                if (!words.insert(word).second) {
                    ++duplicates;
                    continue;
                }
                ranked.push_back({code, word, 0});
            }
            for (size_t i = start; i < ranked.size(); ++i) {
                ranked[i].weight = static_cast<uint32_t>(ranked.size() - i);
            }
            first = next;
        }
        return ranked;
    }

  private:
    static std::string_view code_of(const Row &row) {
        size_t length = 0;
        while (length < kCodeLength && row.code[length] != '\0') ++length;
        return {row.code, length};
    }

    std::vector<Row> rows_;
    std::string arena_;
    size_t limit_;
    bool full_ = false;
};

bool add_line(Rows &rows, Layout layout, const std::vector<std::string_view> &fields) {
    if (fields.size() < 2) return false;
    if (layout == Layout::kWordFirst) {
        if (!is_word(fields[0]) || !is_code(fields[1])) return false;
        const uint64_t frequency = fields.size() > 2 && is_number(fields[2]) ? number(fields[2]) : 0;
        return rows.add(fields[1], fields[0], frequency);
    }
    if (!is_code(fields[0])) return false;
    bool added = false;
    for (size_t i = 1; i < fields.size(); ++i) {
        if (!is_word(fields[i])) continue;
        uint64_t frequency = 0;
        const std::string_view word = fields[i];
        if (i + 1 < fields.size() && is_number(fields[i + 1])) frequency = number(fields[++i]);
        if (!rows.add(fields[0], word, frequency)) return added;
        added = true;
    }
    return added;
}

size_t size_of(const std::string &path) {
    struct stat info {};
    return stat(path.c_str(), &info) == 0 && S_ISREG(info.st_mode) ? static_cast<size_t>(info.st_size) : 0;
}

} // namespace

CodeTableImport import_code_table(const std::string &source, const std::string &target, const CodeTableLimits &limits) {
    CodeTableImport done;
    const auto refused = [&](TableProblem problem) {
        done.problem = problem;
        done.entries = 0;
        return done;
    };
    if (size_of(source) > limits.bytes) return refused(TableProblem::kTooLarge);

    size_t word_first = 0;
    size_t code_first = 0;
    size_t data_lines = 0;
    TableProblem problem = each_line(source, [&](size_t, std::string_view line) {
        ++data_lines;
        const auto fields = fields_of(line);
        if (fields.size() < 2 || is_code(fields[0]) == is_code(fields[1])) return true;
        ++(is_code(fields[0]) ? code_first : word_first);
        return word_first + code_first < kLayoutVotes;
    });
    if (problem != TableProblem::kNone) return refused(problem);
    if (data_lines == 0) return refused(TableProblem::kNoEntries);
    if (word_first + code_first == 0) return refused(TableProblem::kNotACodeTable);
    const Layout layout = word_first >= code_first ? Layout::kWordFirst : Layout::kCodeFirst;

    Rows rows(limits.entries);
    size_t bad = 0;
    problem = each_line(source, [&](size_t line_number, std::string_view line) {
        if (add_line(rows, layout, fields_of(line))) return !rows.full();
        if (rows.full()) return false;
        ++bad;
        if (done.bad_lines.size() < kReportedLines) done.bad_lines.push_back(line_number);
        return true;
    });
    if (problem != TableProblem::kNone) return refused(problem);
    if (rows.full()) return refused(TableProblem::kTooLarge);
    if (bad > rows.size()) return refused(TableProblem::kNotACodeTable);

    size_t duplicates = 0;
    const std::vector<PackedRow> ranked = rows.ranked(duplicates);
    if (!write_packed(target, ranked)) return refused(TableProblem::kWriteFailed);
    done.entries = ranked.size();
    done.skipped = bad + duplicates;
    return done;
}

} // namespace msime::resources
