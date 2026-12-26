#include "query/english_listing.h"

#include "msime/utf8.h"

#include <algorithm>
#include <unordered_set>

namespace msime {

namespace {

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

} // namespace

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

int english_segment(const Candidate &candidate, const std::string &lower) {
    if (candidate.source == Source::EnglishPhrase) return candidate.key == lower ? kExactEnglishPhrase : 3;
    return to_lower_ascii(candidate.text) == lower ? 0 : 2;
}

std::vector<const WordItem *> listable_words(const std::vector<const WordItem *> &found, const RecordedWords &recorded,
                                             const std::string &typed, const std::vector<std::string> &listed_ahead) {
    const std::string lower = to_lower_ascii(typed);
    std::vector<const WordItem *> out;
    std::unordered_set<std::string> shown;
    for (const auto &text : listed_ahead) shown.insert(follow_case(text, typed));
    size_t words = 0;
    int32_t lightest = 0;
    for (const WordItem *item : found) {
        const bool exact = item->value.size() == lower.size() && to_lower_ascii(item->value) == lower;
        if (!exact && !recorded.count({item->key, item->value})) {
            if (words >= kEnglishLimit) {
                if (item->weight < lightest) continue;
            } else if (shown.insert(follow_case(item->value, typed)).second) {
                ++words;
                lightest = item->weight;
            }
        }
        out.push_back(item);
    }
    return out;
}

} // namespace msime
