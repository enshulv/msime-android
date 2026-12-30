#include "arrangement/helpcode.h"

#include "arrangement/externals.h"

#include "msime/utf8.h"

#include <algorithm>
#include <iterator>
#include <unordered_set>

namespace msime {
namespace arrangement {

namespace {

constexpr int kPreferred = 0;
constexpr int kOther = 1;
constexpr int kUnmatched = 2;

bool from_dictionary(const Candidate &candidate) {
    return candidate.source.traits().helpcode == Helpcode::Reorders;
}

std::vector<std::string> han_characters(const std::string &text) {
    std::vector<std::string> out;
    for (const char32_t cp : utf8_to_utf32(text)) {
        if (is_han(cp)) out.push_back(utf32_to_utf8(std::u32string(1, cp)));
    }
    return out;
}

bool code_at(const std::string &code, size_t position, char expected) {
    return code.size() > position && code[position] == expected;
}

template <class Fits> bool any_code(const std::vector<std::string> &codes, Fits fits) {
    return std::any_of(codes.begin(), codes.end(), fits);
}

bool any_has(const std::vector<std::string> &codes, size_t position, char expected) {
    return any_code(codes, [&](const std::string &code) { return code_at(code, position, expected); });
}

bool fits_character(const std::vector<std::string> &owned, const std::string &wanted) {
    return any_code(owned, [&](const std::string &code) { return code.compare(0, wanted.size(), wanted) == 0; });
}

int group_of(const HelpcodeTable &table, const std::string &code, bool prefer_second,
             const std::vector<std::string> &characters) {
    const auto &first = table.codes_of(characters.front());
    const auto &last = table.codes_of(characters.back());
    const bool single = characters.size() == 1;
    if (code.size() > 1) {
        const bool fits = single ? any_code(first, [&](const std::string &owned) { return owned == code; })
                                 : any_has(first, 0, code[0]) && any_has(last, 0, code[1]);
        return fits ? kPreferred : kUnmatched;
    }
    const bool leading = any_has(first, 0, code[0]);
    const bool trailing = single ? any_has(first, 1, code[0]) : any_has(last, 0, code[0]);
    if (prefer_second ? trailing : leading) return kPreferred;
    return (prefer_second ? leading : trailing) ? kOther : kUnmatched;
}

std::string shown_code(const HelpcodeTable &table, const std::vector<std::string> &characters) {
    const std::string &first = table.code_of(characters.front());
    if (characters.size() == 1) return first;
    const std::string &last = table.code_of(characters.back());
    if (first.empty() || last.empty()) return {};
    return {first[0], last[0]};
}

} // namespace

bool helpcode_fits_word(const HelpcodeTable &table, const std::string &code, const std::string &text) {
    const auto characters = han_characters(text);
    return characters.empty() || group_of(table, code, false, characters) != kUnmatched;
}

bool helpcode_fits_syllables(const HelpcodeTable &table, const std::vector<std::string> &codes, const std::string &text,
                             size_t first_syllable) {
    const auto characters = han_characters(text);
    if (characters.size() != utf8_char_count(text)) return true;
    for (size_t i = 0; i < characters.size() && first_syllable + i < codes.size(); ++i) {
        const std::string &wanted = codes[first_syllable + i];
        if (!wanted.empty() && !fits_character(table.codes_of(characters[i]), wanted)) return false;
    }
    return true;
}

void order_by_helpcode(std::vector<Candidate> &candidates, const HelpcodeSplit &split, const HelpcodeTable &table,
                       std::vector<Candidate> literal) {
    if (split.code.empty()) return;
    std::vector<Candidate> groups[kUnmatched + 1];
    std::vector<bool> slots;
    std::vector<Candidate> others;
    for (auto &candidate : candidates) {
        const auto characters =
            from_dictionary(candidate) ? han_characters(candidate.text) : std::vector<std::string>();
        slots.push_back(!characters.empty());
        if (characters.empty()) {
            others.push_back(std::move(candidate));
            continue;
        }
        const int group = group_of(table, split.code, split.prefer_second, characters);
        if (group == kUnmatched && split.code.size() > 1) continue;
        groups[group].push_back(std::move(candidate));
    }

    std::vector<Candidate> ordered;
    std::unordered_set<std::string> seen;
    for (const auto &candidate : others) seen.insert(candidate.text);
    for (auto *group : {&groups[kPreferred], &groups[kOther], &literal, &groups[kUnmatched]}) {
        for (auto &candidate : *group) {
            if (seen.insert(candidate.text).second) ordered.push_back(std::move(candidate));
        }
    }

    std::vector<Candidate> out;
    auto other = others.begin();
    auto next = ordered.begin();
    for (const bool reordered : slots) {
        if (!reordered) {
            out.push_back(std::move(*other++));
        } else if (next != ordered.end()) {
            out.push_back(std::move(*next++));
        }
    }
    std::move(next, ordered.end(), std::back_inserter(out));
    candidates = std::move(out);
}

void annotate_helpcode(std::vector<Candidate> &candidates, const HelpcodeTable &table, bool second_uppercase_only) {
    for (auto &candidate : candidates) {
        if (!from_dictionary(candidate)) continue;
        const auto characters = han_characters(candidate.text);
        if (characters.empty()) continue;
        std::string code = shown_code(table, characters);
        if (code.empty()) continue;
        const std::string upper = to_upper_ascii(code);
        code = second_uppercase_only ? code.substr(0, 1) + upper.substr(1) : upper;
        candidate.annotation = "(" + code + ")";
    }
}

void drop_unfit_externals(std::vector<Candidate> &candidates, const HelpcodeSplit &split, const HelpcodeTable *table) {
    if (!table || !split.active() || !split.readings.front().constrained()) return;
    const auto &codes = split.readings.front().syllable_codes;
    candidates.erase(std::remove_if(candidates.begin(), candidates.end(),
                                    [&](const Candidate &candidate) {
                                        return !from_dictionary(candidate) &&
                                               !helpcode_fits_syllables(*table, codes, candidate.text, 0);
                                    }),
                     candidates.end());
}

} // namespace arrangement
} // namespace msime
