#include "providers/latin.h"

#include "msime/resources/latin_words.h"
#include "msime/syllables.h"
#include "msime/utf8.h"

#include <algorithm>
#include <string_view>

namespace msime {
namespace providers {

namespace {

constexpr size_t kShortestInput = 2;
constexpr size_t kShortestCompletionInput = 3;
constexpr size_t kCompletions = 2;

constexpr std::u32string_view kPlateProvinces = U"京津沪渝冀豫云辽黑湘皖鲁新苏浙赣鄂桂甘晋蒙陕吉闽贵粤青藏川宁琼";

enum class Match { None, Whole, Completion };

struct Found {
    const LatinWord *word;
    bool mine;
};

bool is_plate(const std::string &text) {
    const std::u32string chars = utf8_to_utf32(text);
    return chars.size() == 2 && kPlateProvinces.find(chars[0]) != std::u32string_view::npos && chars[1] >= U'A' &&
           chars[1] <= U'Z';
}

struct Matcher {
    const std::vector<std::vector<std::string>> &codes;
    const std::string &typed;
    size_t required;

    Match from(size_t unit, size_t at) const {
        if (at == typed.size()) {
            if (unit == codes.size()) return Match::Whole;
            return unit >= required ? Match::Completion : Match::None;
        }
        if (unit == codes.size()) return Match::None;
        Match best = Match::None;
        const size_t left = typed.size() - at;
        for (const std::string &code : codes[unit]) {
            Match found = Match::None;
            if (code.size() <= left) {
                if (typed.compare(at, code.size(), code) == 0) found = from(unit + 1, at + code.size());
            } else if (code.compare(0, left, typed, at, left) == 0 && unit >= required) {
                found = Match::Completion;
            }
            if (found == Match::Whole) return found;
            if (found != Match::None) best = found;
        }
        return best;
    }
};

Match match(const LatinWord &word, const std::string &typed, const SyllableCodes &codes_of) {
    const std::u32string text = utf8_to_utf32(word.text);
    if (text.size() != word.units.size()) return Match::None;
    std::vector<bool> letters;
    std::vector<std::vector<std::string>> codes;
    for (size_t i = 0; i < text.size(); ++i) {
        const bool letter = text[i] < 0x80;
        letters.push_back(letter);
        codes.push_back(letter ? std::vector<std::string>{word.units[i]} : codes_of(word.units[i]));
    }
    size_t required = static_cast<size_t>(std::find(letters.begin(), letters.end(), true) - letters.begin());
    while (required < letters.size() && letters[required]) ++required;
    return Matcher{codes, typed, required}.from(0, 0);
}

void keep_one_of_mine(std::vector<Found> &found, size_t limit) {
    if (found.size() <= limit) return;
    const auto kept = found.begin() + static_cast<std::ptrdiff_t>(limit);
    const auto mine = [](const Found &each) { return each.mine; };
    if (std::none_of(found.begin(), kept, mine)) {
        const auto left_out = std::find_if(kept, found.end(), mine);
        if (left_out != found.end()) *(kept - 1) = *left_out;
    }
    found.erase(kept, found.end());
}

bool built_in(const UserWord &word) {
    const auto &words = latin_words();
    return std::any_of(words.begin(), words.end(), [&](const LatinWord &each) {
        return each.text == word.value && join_key(each.units) == word.key;
    });
}

std::string typed_letters(const std::string &input) {
    std::string typed = to_lower_ascii(input);
    typed.erase(std::remove(typed.begin(), typed.end(), '\''), typed.end());
    return typed;
}

using SeedWords = std::vector<const learning::SeedWord *>;

void reachable(SeedWords::const_iterator first, SeedWords::const_iterator last, size_t unit_at, size_t typed_at,
               const std::string &typed, const SyllableCodes &codes_of, SeedWords &found) {
    if (typed_at == typed.size()) {
        found.insert(found.end(), first, last);
        return;
    }
    const size_t left = typed.size() - typed_at;
    while (first != last) {
        const std::string &key = (*first)->key;
        if (key.size() <= unit_at) {
            ++first;
            continue;
        }
        const size_t end = std::min(key.find('\'', unit_at), key.size());
        const std::string unit = key.substr(unit_at, end - unit_at);
        const auto next = std::partition_point(first, last, [&](const learning::SeedWord *word) {
            return word->key.compare(unit_at, unit.size(), unit) == 0 &&
                   (word->key.size() == end || word->key[end] == '\'');
        });
        std::vector<std::string> codes = codes_of(unit);
        if (unit.size() == 1) codes.push_back(unit);
        std::vector<size_t> reached;
        for (const std::string &code : codes) {
            const size_t length = std::min(code.size(), left);
            if (length != 0 && typed.compare(typed_at, length, code, 0, length) == 0)
                reached.push_back(typed_at + length);
        }
        std::sort(reached.begin(), reached.end());
        reached.erase(std::unique(reached.begin(), reached.end()), reached.end());
        for (const size_t at : reached) reachable(first, next, end + 1, at, typed, codes_of, found);
        first = next;
    }
}

} // namespace

std::vector<LatinWord> user_latin_words(const UserDictionary &user) {
    std::vector<LatinWord> out;
    for (const UserWord *word : user.with_prefix(DictionaryKind::Latin, "")) {
        if (word->deleted || (word->origin == learning::Origin::Learned && !built_in(*word))) continue;
        out.push_back({word->value, split_key(word->key), is_plate(word->value), word->weight / learning::kWeightUnit});
    }
    return out;
}

std::vector<LatinWord> seeded_latin_words(const UserDictionary &user, const std::string &input,
                                          const SyllableCodes &codes_of) {
    std::vector<LatinWord> out;
    const std::string typed = typed_letters(input);
    if (typed.size() < kShortestInput) return out;
    const SeedWords &words = user.seeds().letter_words();
    std::vector<const learning::SeedWord *> found;
    reachable(words.begin(), words.end(), 0, 0, typed, codes_of, found);
    std::sort(found.begin(), found.end());
    found.erase(std::unique(found.begin(), found.end()), found.end());
    for (const learning::SeedWord *word : found) {
        if (user.owns(DictionaryKind::Latin, word->key, word->text)) continue;
        const UserWord *own = user.find(DictionaryKind::Latin, word->key, word->text);
        const int weight = own ? static_cast<int>(own->weight / learning::kWeightUnit) : word->weight;
        out.push_back({word->text, split_key(word->key), word->whole_only || is_plate(word->text), weight});
    }
    return out;
}

std::vector<Offer> latin(const std::vector<LatinWord> &words, const std::string &input, const SyllableCodes &codes_of,
                         const std::vector<LatinWord> &mine, const std::vector<LatinWord> &seeded) {
    const std::string typed = typed_letters(input);
    std::vector<Offer> out;
    if (typed.size() < kShortestInput) return out;

    std::vector<Found> whole;
    std::vector<Found> longer;
    const auto collect = [&](const LatinWord &word, bool own) {
        const Match found = match(word, typed, codes_of);
        if (found == Match::Whole) whole.push_back({&word, own});
        if (found == Match::Completion && !word.whole_only && typed.size() >= kShortestCompletionInput)
            longer.push_back({&word, own});
    };
    for (const auto &word : mine) collect(word, true);
    for (const auto &word : words) {
        const bool replaced = std::any_of(mine.begin(), mine.end(), [&](const LatinWord &own) {
            return own.text == word.text && own.units == word.units;
        });
        if (!replaced) collect(word, false);
    }
    for (const auto &word : seeded) collect(word, false);
    std::stable_sort(whole.begin(), whole.end(), [](const Found &a, const Found &b) {
        return a.mine != b.mine ? a.mine : a.word->weight > b.word->weight;
    });
    std::stable_sort(longer.begin(), longer.end(), [](const Found &a, const Found &b) {
        return a.word->weight != b.word->weight ? a.word->weight > b.word->weight : a.mine && !b.mine;
    });
    keep_one_of_mine(longer, kCompletions);
    for (const auto *list : {&whole, &longer}) {
        for (const Found &found : *list) {
            out.push_back(Offer{found.word->text, "", 0, typed, 0, list == &longer});
        }
    }
    return out;
}

} // namespace providers
} // namespace msime
