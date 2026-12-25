// SPDX-License-Identifier: MIT
// Ported from talisman phonetics/phonex, Copyright (c) 2016-2020 Guillaume Plique (Yomguithereal)
#include "lookup/phonex.h"

#include "msime/utf8.h"

namespace msime {

namespace {

bool is_one_of(char ch, std::string_view set) {
    return ch != '\0' && set.find(ch) != std::string_view::npos;
}

std::string letters_of(std::string_view name) {
    std::string out;
    for (const char ch : to_upper_ascii(name)) {
        if (is_ascii_letter(ch)) out.push_back(ch);
    }
    while (!out.empty() && out.back() == 'S') out.pop_back();
    return out;
}

void rewrite_initials(std::string &name) {
    struct Cluster {
        std::string_view from;
        char to;
    };
    constexpr Cluster kClusters[] = {{"KN", 'N'}, {"PH", 'F'}, {"WR", 'R'}};
    for (const auto &cluster : kClusters) {
        if (starts_with(name, cluster.from)) {
            name.replace(0, cluster.from.size(), 1, cluster.to);
            break;
        }
    }
    if (!name.empty() && name.front() == 'H') name.erase(0, 1);
    if (name.empty()) return;
    struct Group {
        std::string_view letters;
        char to;
    };
    constexpr Group kGroups[] = {{"AEIOUY", 'A'}, {"BP", 'B'}, {"VF", 'F'}, {"KQC", 'C'}, {"JG", 'G'}, {"ZS", 'S'}};
    for (const auto &group : kGroups) {
        if (is_one_of(name.front(), group.letters)) {
            name.front() = group.to;
            break;
        }
    }
}

} // namespace

std::string phonex(std::string_view word) {
    std::string name = letters_of(word);
    rewrite_initials(name);
    if (name.empty()) return {};
    std::string code(1, name.front());
    char last = code.back();
    for (size_t i = 1; i < name.size(); ++i) {
        const char letter = name[i];
        const char next = i + 1 < name.size() ? name[i + 1] : '\0';
        const bool sounds = is_one_of(next, "AEIOUY") || i + 1 == name.size();
        char digit = '0';
        if (is_one_of(letter, "BPFV")) {
            digit = '1';
        } else if (is_one_of(letter, "CSKGJQXZ")) {
            digit = '2';
        } else if (letter == 'D' || letter == 'T') {
            if (next != 'C') digit = '3';
        } else if (letter == 'L') {
            if (sounds) digit = '4';
        } else if (letter == 'M' || letter == 'N') {
            if (next == 'D' || next == 'G') name[i + 1] = letter;
            digit = '5';
        } else if (letter == 'R') {
            if (sounds) digit = '6';
        }
        if (digit != last && digit != '0') code.push_back(digit);
        last = code.back();
    }
    return code;
}

} // namespace msime
