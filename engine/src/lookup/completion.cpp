#include "lookup/completion.h"

#include "msime/syllables.h"
#include "msime/utf8.h"

#include <algorithm>
#include <tuple>

namespace msime {

namespace {

constexpr int32_t kBuiltinFloorWeight = 10;
constexpr size_t kScanLimit = 4096;
constexpr size_t kAnnotationKeyLimit = 12;

[[maybe_unused]] const WordItem &word(const WordItem &item) {
    return item;
}
[[maybe_unused]] const WordItem &word(const WordItem *item) {
    return *item;
}

bool has_ascii(const std::string &text) {
    return std::any_of(text.begin(), text.end(), [](char ch) { return static_cast<unsigned char>(ch) < 0x80; });
}

std::string annotation_for_key(const std::string &key) {
    if (key.size() > kAnnotationKeyLimit) return {};
    std::string out;
    for (const char ch : key) {
        if (ch != '\'') out.push_back(ch);
    }
    return out;
}

bool may_be_extended(const Candidate &first, int min_chars) {
    const bool word_or_sentence = first.source == source::kQuanpin || first.source == source::kUser ||
                                  first.source == source::kFuzzy || first.source == source::kSentence;
    if (!word_or_sentence || !first.whole || has_ascii(first.text)) return false;
    const Segments syllables = split_key(first.key);
    const size_t chars = utf8_char_count(first.text);
    return has_only_complete_syllables(syllables) && chars >= static_cast<size_t>(min_chars) &&
           chars == syllables.size();
}

bool ranks_above(const WordItem &a, const WordItem &b) {
    return std::make_tuple(-static_cast<int64_t>(a.weight), utf8_char_count(a.value), a.value) <
           std::make_tuple(-static_cast<int64_t>(b.weight), utf8_char_count(b.value), b.value);
}

} // namespace

std::optional<Candidate> complete_long_word(const Candidate &first, const Dictionary &dict, const UserDictionary *user,
                                            int min_chars) {
    if (!may_be_extended(first, min_chars)) return std::nullopt;
    const bool guessed = first.source == source::kSentence;
    const auto longer = dict.lookup_prefix(first.key, kScanLimit);
    std::vector<const WordItem *> matching;
    for (const auto &entry : longer) {
        const WordItem &item = word(entry);
        if (guessed || starts_with(item.value, first.text)) matching.push_back(&item);
    }

    const WordItem *best = nullptr;
    for (const auto *item : matching) {
        const bool chosen_before = user && user->weight_of(item->key, item->value) > 0;
        const bool displayable = guessed || item->weight > kBuiltinFloorWeight || chosen_before || matching.size() == 1;
        if (displayable && (!best || ranks_above(*item, *best))) best = item;
    }
    if (!best) return std::nullopt;
    return Candidate{
        best->value,  best->key, source::kCompletion, annotation_for_key(best->key), 0.0, first.consumed_raw, true,
        best->weight, false};
}

} // namespace msime
