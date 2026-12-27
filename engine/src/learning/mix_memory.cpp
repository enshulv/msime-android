#include "learning/mix_memory.h"

#include "msime/utf8.h"

#include <algorithm>
#include <cstdlib>

namespace msime {
namespace learning {

namespace {

constexpr const char *kEnglishScope = "english-position";
constexpr const char *kPhraseScope = "phrase-step";
constexpr int kUnlearned = -1;

struct Slot {
    int value = kUnlearned;
    int count = 0;
};

Slot slot_of(const UserDictionary &user, const char *scope, const std::string &key) {
    const std::string *stored = user.slot(scope, key);
    if (!stored) return {};
    Slot slot;
    char *end = nullptr;
    slot.value = static_cast<int>(std::strtol(stored->c_str(), &end, 10));
    slot.count = static_cast<int>(std::strtol(end, nullptr, 10));
    return slot;
}

void count_towards(UserDictionary &user, const char *scope, const std::string &key, int value, int trigger_count) {
    Slot slot = slot_of(user, scope, key);
    if (++slot.count >= trigger_count) slot = {value, 0};
    user.commit({SlotRecord{scope, key, std::to_string(slot.value) + " " + std::to_string(slot.count)}});
}

bool is_ordinary(const Candidate &candidate) {
    return candidate.fixed_position <= 0 && candidate.source.traits().mixing == Mixing::Word;
}

std::optional<size_t> first_unfixed(const Shown &shown, Source from) {
    for (size_t i = 0; i < shown.candidates.size(); ++i) {
        const Candidate &candidate = shown.candidates[i];
        if (candidate.source == from && candidate.fixed_position <= 0) return i;
    }
    return std::nullopt;
}

int rank_of(const Shown &shown, size_t index) {
    return static_cast<int>(std::count_if(shown.candidates.begin(),
                                          shown.candidates.begin() + static_cast<std::ptrdiff_t>(index),
                                          [](const Candidate &c) { return c.source != Source::Raw; }));
}

void learn_english(UserDictionary &user, const Shown &shown, size_t index, const std::string &input,
                   const MixLearning &learning) {
    const auto english = first_unfixed(shown, Source::English);
    if (!english) return;
    const Candidate &picked = shown.candidates[index];
    EnglishPick pick = EnglishPick::Earlier;
    if (index == *english) {
        pick = EnglishPick::Itself;
    } else if (index > *english) {
        pick = picked.source.traits().after_english == AfterEnglish::Aside ? EnglishPick::Other : EnglishPick::Later;
    }
    const auto position = english_position_after(learning.rules, rank_of(shown, *english), pick, rank_of(shown, index));
    if (position) count_towards(user, kEnglishScope, input, *position, learning.trigger_count);
}

void learn_phrase_step(UserDictionary &user, const Shown &shown, size_t index, const std::string &code,
                       const MixLearning &learning) {
    if (!first_unfixed(shown, Source::QuickPhrase)) return;
    const Candidate &picked = shown.candidates[index];
    const int step = phrase_step_of(user, code);
    std::optional<int> next;
    if (picked.source == Source::QuickPhrase) {
        next = phrase_step_after_phrase(learning.rules, step);
    } else if (is_ordinary(picked)) {
        const auto rank = std::count_if(shown.candidates.begin(),
                                        shown.candidates.begin() + static_cast<std::ptrdiff_t>(index), is_ordinary);
        next = phrase_step_after_word(learning.rules, step, static_cast<int>(rank));
    }
    if (next) count_towards(user, kPhraseScope, code, *next, learning.trigger_count);
}

} // namespace

std::optional<int> english_position_of(const UserDictionary &user, const std::string &input) {
    const int position = slot_of(user, kEnglishScope, input).value;
    if (position == kUnlearned) return std::nullopt;
    return position;
}

std::optional<SlotRecord> forgotten_english_position(const UserDictionary &user, const std::string &input) {
    if (!english_position_of(user, input)) return std::nullopt;
    return SlotRecord{kEnglishScope, input, std::to_string(kUnlearned) + " 0"};
}

int phrase_step_of(const UserDictionary &user, const std::string &code) {
    return std::max(slot_of(user, kPhraseScope, code).value, 0);
}

void learn_positions(const LearningPermit &, UserDictionary &user, const Shown &shown, size_t index,
                     const MixLearning &learning) {
    const bool lowercase = !shown.input.empty() && std::all_of(shown.input.begin(), shown.input.end(),
                                                               [](char ch) { return ch >= 'a' && ch <= 'z'; });
    const bool grid_codes = !shown.grid_slot.empty() && !shown.input.empty();
    if ((!lowercase && !grid_codes) || learning.rules.mode == FrequencyMode::Disabled) return;
    if (lowercase) learn_english(user, shown, index, shown.input, learning);
    if (learning.phrases) learn_phrase_step(user, shown, index, shown.input, learning);
}

} // namespace learning
} // namespace msime
