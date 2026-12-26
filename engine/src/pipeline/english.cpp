#include "pipeline/english.h"

#include "arrangement/english.h"
#include "learning/english_words.h"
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
                       [&](const auto *item) { return item->value == typed; });
}

bool learns_on_enter(const SessionOptions &options, const Dictionary *english, const CompositionReading &reading,
                     const std::string &typed, const std::string &committed) {
    if (!options.enter_learns_english_word || !options.learning_enabled) return false;
    if (typed.empty() || typed.size() > kLongestLearned || !only_letters(typed) || committed != typed) return false;
    if (already_listed(english, typed)) return false;
    if (options.mode == InputMode::English) return true;
    const bool pinyin = options.scheme == InputScheme::Quanpin || options.scheme == InputScheme::Shuangpin;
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

void learn_entered(UserDictionary *user, const SessionOptions &options, const Dictionary *english,
                   const CompositionReading &reading, const std::string &typed, const std::string &committed) {
    if (user && learns_on_enter(options, english, reading, typed, committed)) learning::add_english_word(*user, typed);
}

} // namespace pipeline
} // namespace msime
