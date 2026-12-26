#include "arrangement/english.h"

#include "msime/utf8.h"

#include <algorithm>
#include <tuple>
#include <unordered_set>

namespace msime {
namespace arrangement {

namespace {

constexpr size_t kEnglishLimit = 1000;

bool is_upper(char ch) {
    return ch >= 'A' && ch <= 'Z';
}

bool begins_with_typed(const std::string &word, const std::string &typed) {
    return starts_with(to_lower_ascii(word), to_lower_ascii(typed));
}

bool overlay_on_letters(std::string &word, const std::string &typed) {
    size_t next = 0;
    for (char &ch : word) {
        if (next == typed.size()) break;
        if (!is_ascii_letter(ch)) continue;
        if (to_lower_ascii(std::string(1, ch)) != to_lower_ascii(typed.substr(next, 1))) return false;
        ch = typed[next++];
    }
    return next == typed.size();
}

std::string follow_case(const std::string &word, const std::string &typed) {
    if (std::none_of(typed.begin(), typed.end(), is_upper)) return word;
    if (typed.size() > 1 && std::all_of(typed.begin(), typed.end(), is_upper)) return to_upper_ascii(word);
    if (begins_with_typed(word, typed)) return typed + word.substr(typed.size());
    std::string out = word;
    if (overlay_on_letters(out, typed)) return out;
    out = word;
    if (is_upper(typed.front()) && !out.empty()) out.replace(0, 1, to_upper_ascii(out.substr(0, 1)));
    return out;
}

void cast_and_dedupe(std::vector<Candidate> &candidates, const std::string &typed) {
    std::vector<Candidate> out;
    std::unordered_set<std::string> seen;
    for (auto &candidate : candidates) {
        candidate.word = candidate.text;
        candidate.text = follow_case(candidate.word, typed);
        if (!seen.insert(candidate.text).second) continue;
        out.push_back(std::move(candidate));
        if (out.size() == kEnglishLimit) break;
    }
    candidates = std::move(out);
}

Candidate as_typed(const std::string &typed) {
    Candidate candidate;
    candidate.text = typed;
    candidate.key = to_lower_ascii(typed);
    candidate.source = Source::Raw;
    candidate.consumed_raw = static_cast<int>(typed.size());
    return candidate;
}

} // namespace

void arrange_english(std::vector<Candidate> &candidates, const std::string &typed) {
    if (candidates.empty()) {
        candidates.push_back(as_typed(typed));
        return;
    }
    const std::string lower = to_lower_ascii(typed);
    std::vector<std::pair<std::string, Candidate>> keyed;
    keyed.reserve(candidates.size());
    for (auto &candidate : candidates) {
        std::string folded = to_lower_ascii(candidate.text);
        keyed.emplace_back(std::move(folded), std::move(candidate));
    }
    std::sort(keyed.begin(), keyed.end(), [&](const auto &a, const auto &b) {
        const bool first = a.first != lower;
        const bool second = b.first != lower;
        const size_t a_size = a.first.size();
        const size_t b_size = b.first.size();
        return std::tie(first, b.second.score, b.second.weight, a_size, a.first, a.second.text) <
               std::tie(second, a.second.score, a.second.weight, b_size, b.first, b.second.text);
    });
    candidates.clear();
    for (auto &entry : keyed) candidates.push_back(std::move(entry.second));
    cast_and_dedupe(candidates, typed);
}

void arrange_corrections(std::vector<Candidate> &candidates, const std::string &typed, bool marked) {
    for (auto &candidate : candidates) {
        candidate.source = Source::EnglishCorrection;
        candidate.consumed_raw = static_cast<int>(typed.size());
        candidate.marked = marked;
    }
    cast_and_dedupe(candidates, typed);
    candidates.insert(candidates.begin(), as_typed(typed));
}

} // namespace arrangement
} // namespace msime
