#include "learning/japanese_order.h"

#include "learning/line_format.h"
#include "msime/utf8.h"

#include <algorithm>
#include <iterator>

namespace msime {
namespace learning {

namespace {

constexpr const char *kScope = "japanese";
constexpr double kStep = 0.001;
constexpr double kTop = 100.0;

std::string order_key(const Candidate &candidate, const std::string &kana, int whole) {
    return candidate.consumed_raw == whole ? kana : kana + '\t' + candidate.key;
}

int whole_length(const std::vector<Candidate> &candidates) {
    int whole = 0;
    for (const auto &candidate : candidates) whole = std::max(whole, candidate.consumed_raw);
    return whole;
}

std::vector<std::string> remembered(const UserDictionary &user, const std::string &key) {
    const std::string *value = user.order(kScope, key);
    std::vector<std::string> out;
    if (!value) return out;
    for (const auto part : split_on(*value, '\n')) out.emplace_back(part);
    return out;
}

void add_user_words(std::vector<Candidate> &candidates, const UserDictionary &user, const std::string &kana,
                    int consumed) {
    std::vector<Candidate> words;
    for (const UserWord *word : user.at_key(DictionaryKind::Japanese, kana)) {
        if (word->deleted || word->origin == Origin::Learned) continue;
        const auto found = std::find_if(candidates.begin(), candidates.end(), [&](const Candidate &item) {
            return item.consumed_raw == consumed && item.text == word->value;
        });
        if (found != candidates.end()) candidates.erase(found);
        Candidate added;
        added.text = word->value;
        added.key = kana;
        added.source = Source::Japanese;
        added.consumed_raw = consumed;
        added.is_user = true;
        added.kind = DictionaryKind::Japanese;
        words.push_back(std::move(added));
    }
    const auto first = std::find_if(candidates.begin(), candidates.end(),
                                    [&](const Candidate &item) { return item.consumed_raw == consumed; });
    candidates.insert(first, std::make_move_iterator(words.begin()), std::make_move_iterator(words.end()));
}

void apply_order(std::vector<Candidate> &candidates, const UserDictionary &user, const std::string &key,
                 const std::vector<size_t> &slots) {
    const std::vector<std::string> head = remembered(user, key);
    if (head.empty()) return;
    std::vector<Candidate> group;
    for (const size_t slot : slots) group.push_back(candidates[slot]);
    const auto rank = [&](const Candidate &candidate) {
        return std::find(head.begin(), head.end(), candidate.text) - head.begin();
    };
    std::stable_sort(group.begin(), group.end(),
                     [&](const Candidate &a, const Candidate &b) { return rank(a) < rank(b); });
    for (size_t i = 0; i < slots.size(); ++i) candidates[slots[i]] = std::move(group[i]);
}

} // namespace

void arrange_japanese(std::vector<Candidate> &candidates, const UserDictionary &user, const JapaneseReading &reading) {
    candidates.erase(std::remove_if(candidates.begin(), candidates.end(),
                                    [&](const Candidate &candidate) {
                                        return user.deleted(DictionaryKind::Japanese, candidate.key, candidate.text);
                                    }),
                     candidates.end());
    std::vector<std::string> prefixes;
    std::string kana;
    for (const auto &part : reading.kana) prefixes.push_back(kana += part);
    for (size_t i = 0; i < prefixes.size(); ++i) add_user_words(candidates, user, prefixes[i], reading.ends[i]);
    const int whole = whole_length(candidates);
    std::vector<std::pair<std::string, std::vector<size_t>>> groups;
    for (size_t i = 0; i < candidates.size(); ++i) {
        const std::string key = order_key(candidates[i], kana, whole);
        auto found = std::find_if(groups.begin(), groups.end(), [&](const auto &group) { return group.first == key; });
        if (found == groups.end()) found = groups.insert(groups.end(), {key, {}});
        found->second.push_back(i);
    }
    for (const auto &group : groups) apply_order(candidates, user, group.first, group.second);
    for (size_t i = 0; i < candidates.size(); ++i) candidates[i].score = kTop - kStep * static_cast<double>(i);
}

size_t japanese_place(const std::vector<Candidate> &candidates, size_t index) {
    size_t place = 0;
    for (size_t i = 0; i < index; ++i) {
        if (candidates[i].consumed_raw == candidates[index].consumed_raw) ++place;
    }
    return place;
}

OrderRecord japanese_move(const UserDictionary &user, const std::vector<Candidate> &candidates, size_t index,
                          const std::string &kana, size_t to) {
    const std::string key = order_key(candidates[index], kana, whole_length(candidates));
    std::vector<std::string> texts;
    for (const auto &candidate : candidates) {
        if (candidate.consumed_raw == candidates[index].consumed_raw) texts.push_back(candidate.text);
    }
    const size_t from = japanese_place(candidates, index);
    texts.erase(texts.begin() + static_cast<std::ptrdiff_t>(from));
    texts.insert(texts.begin() + static_cast<std::ptrdiff_t>(std::min(to, texts.size())), candidates[index].text);
    texts.resize(std::min(texts.size(), std::max(to + 1, remembered(user, key).size())));
    std::string value;
    for (const auto &text : texts) value += (value.empty() ? "" : "\n") + text;
    return {kScope, key, value};
}

} // namespace learning
} // namespace msime
