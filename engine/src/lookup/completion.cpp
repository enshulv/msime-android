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
constexpr size_t kCharactersTheModelJudges = 2;
constexpr double kAcceptedContinuationLog10 = -3.5;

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
    if (first.source.traits().extension != Extension::Extends || !first.whole || has_ascii(first.text)) return false;
    const Segments syllables = split_key(first.key);
    const size_t chars = utf8_char_count(first.text);
    return has_only_complete_syllables(syllables) && chars >= static_cast<size_t>(min_chars) &&
           chars == syllables.size();
}

double continuation_log10(const LanguageModel &model, const std::string &longer, size_t head_characters) {
    return model.phrase_log10(longer) - model.phrase_log10(utf8_take_first(longer, head_characters));
}

struct Completion {
    const WordItem *item;
    bool learned = false;
    double model_score = 0.0;
};

auto rank_of(const Completion &completion) {
    return std::make_tuple(!completion.learned, -completion.model_score, -completion.item->score_weight(),
                           utf8_char_count(completion.item->value), completion.item->value);
}

} // namespace

std::optional<Candidate> complete_long_word(const Candidate &first, const Dictionary &dict, int min_chars,
                                            const LanguageModel *model) {
    if (!may_be_extended(first, min_chars)) return std::nullopt;
    const bool guessed = first.source == Source::Sentence;
    const auto longer = dict.lookup_prefix(first.key, kScanLimit);
    std::vector<const WordItem *> matching;
    for (const auto &entry : longer) {
        const WordItem &item = word(entry);
        if (guessed || starts_with(item.value, first.text)) matching.push_back(&item);
    }

    if (model && !model->loaded()) model = nullptr;
    const size_t head = utf8_char_count(first.text);
    std::optional<Completion> best;
    for (const auto *item : matching) {
        const bool chosen_before = item->effective >= 0;
        bool displayable = guessed || item->weight > kBuiltinFloorWeight || chosen_before || matching.size() == 1;
        Completion completion{item};
        if (model && chosen_before) {
            completion.learned = true;
        } else if (model) {
            completion.model_score = continuation_log10(*model, item->value, head);
            displayable = displayable || (utf8_char_count(item->value) >= head + kCharactersTheModelJudges &&
                                          completion.model_score >= kAcceptedContinuationLog10);
        }
        if (displayable && (!best || rank_of(completion) < rank_of(*best))) best = completion;
    }
    if (!best) return std::nullopt;
    const WordItem &chosen = *best->item;
    Candidate row;
    row.text = chosen.value;
    row.key = chosen.key;
    row.source = Source::Completion;
    row.annotation = annotation_for_key(chosen.key);
    row.consumed_raw = first.consumed_raw;
    row.weight = chosen.weight;
    return row;
}

} // namespace msime
