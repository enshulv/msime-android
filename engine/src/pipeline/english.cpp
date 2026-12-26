#include "pipeline/english.h"

#include "arrangement/english.h"
#include "learning/english_words.h"
#include "msime/resources/word_of.h"
#include "msime/types/scheme_traits.h"
#include "msime/utf8.h"

#include <algorithm>

namespace msime {
namespace pipeline {

namespace {

constexpr size_t kShortestCorrected = 4;
constexpr size_t kLongestLearned = 64;

bool only_letters(const std::string &text) {
    return std::all_of(text.begin(), text.end(), is_ascii_letter);
}

bool cuts_into_pinyin(const CompositionReading &reading) {
    return !reading.syllables.empty() && std::all_of(reading.syllables.begin(), reading.syllables.end(),
                                                     [](const Syllable &syllable) { return syllable.complete; });
}

bool already_listed(const Dictionary *english, const std::string &typed) {
    if (!english || !english->loaded()) return false;
    const auto &same_letters = english->lookup(to_lower_ascii(typed));
    return std::any_of(same_letters.begin(), same_letters.end(),
                       [&](const auto &found) { return word_of(found).value == typed; });
}

bool learns_on_enter(const SessionOptions &options, const Dictionary *english, const CompositionReading &reading,
                     const std::string &typed, const std::string &committed) {
    if (!options.enter_learns_english_word) return false;
    if (typed.empty() || typed.size() > kLongestLearned || !only_letters(typed) || committed != typed) return false;
    if (already_listed(english, typed)) return false;
    if (options.mode == InputMode::English) return true;
    const bool pinyin = types_pinyin_letters(traits_of(options.scheme));
    return options.mode == InputMode::Chinese && pinyin && !cuts_into_pinyin(reading);
}

} // namespace

void finish_english(const Query &query, Lookup &lookup, std::vector<Candidate> &candidates) {
    const std::string &typed = query.composition.literal();
    if (candidates.empty() && typed.size() >= kShortestCorrected && only_letters(typed)) {
        std::vector<Candidate> corrections = lookup.correct_english(query);
        if (!corrections.empty()) {
            arrangement::arrange_corrections(corrections, typed, query.options.autocorrect_marker);
            candidates = std::move(corrections);
            return;
        }
    }
    arrangement::arrange_english(candidates, typed);
}

void finish_temporary_english(const std::string &typed, std::vector<Candidate> &candidates) {
    if (typed.empty()) return;
    if (!candidates.empty()) arrangement::arrange_english(candidates, typed);
    Candidate as_typed;
    as_typed.text = typed;
    as_typed.key = to_lower_ascii(typed);
    as_typed.source = Source::Raw;
    as_typed.consumed_raw = static_cast<int>(typed.size() + 1);
    candidates.insert(candidates.begin(), std::move(as_typed));
    for (auto &candidate : candidates) {
        candidate.consumed_raw = static_cast<int>(typed.size() + 1);
        candidate.spaced = true;
    }
}

void learn_entered(UserDictionary *user, const SessionOptions &options, const Dictionary *english,
                   const CompositionReading &reading, const std::string &typed, const std::string &committed,
                   int64_t now) {
    const auto permit = LearningPermit::when(options.learning_enabled);
    if (permit && user && learns_on_enter(options, english, reading, typed, committed))
        learning::add_english_word(*permit, *user, typed, now);
}

} // namespace pipeline
} // namespace msime
