#include "pipeline/learning_ops.h"

#include "learning/mix_memory.h"
#include "learning/personal_counts.h"
#include "learning/pick_rules.h"

#include "msime/resources/local_tables.h"
#include "msime/types/scheme_traits.h"
#include "msime/utf8.h"

#include <algorithm>
#include <optional>

namespace msime {
namespace pipeline {

namespace {

int64_t ceiling_of(const UserDictionary &user, const Dictionary &dictionary, const std::string &key) {
    int64_t highest = 0;
    for (const WordItem *item : dictionary.lookup(key)) {
        highest = std::max(highest, user.effective(DictionaryKind::Pinyin, key, item->value, item->weight));
    }
    for (const UserWord *word : user.at_key(DictionaryKind::Pinyin, key)) {
        if (!word->deleted) highest = std::max(highest, word->weight);
    }
    return highest;
}

bool spells_a_word(const Candidate &candidate) {
    return candidate.kind == DictionaryKind::Pinyin && candidate.weight > 0 &&
           candidate.source.traits().piece == Piece::SpellsWord;
}

std::optional<learning::PickedWord> join_pieces(UserDictionary &user, const Dictionary &dictionary,
                                                const learning::Pieces &pieces, int64_t now) {
    if (pieces.spoiled || pieces.parts.size() < 2) return std::nullopt;
    std::string key;
    std::string text;
    for (const auto &part : pieces.parts) {
        if (!key.empty()) key += '\'';
        key += part.first;
        text += part.second;
    }
    const auto &known = dictionary.lookup(key);
    const bool listed =
        std::any_of(known.begin(), known.end(), [&](const WordItem *item) { return item->value == text; });
    if (!listed && !user.find(DictionaryKind::Pinyin, key, text)) {
        user.commit({learning::EntryRecord{{DictionaryKind::Pinyin, key, text},
                                           learning::kPieceWeight * learning::kWeightUnit,
                                           0,
                                           learning::Origin::Added,
                                           now}});
    }
    return learning::PickedWord{key, text};
}

std::optional<learning::PickedWord> collect_piece(UserDictionary &user, const Resources &resources,
                                                  const learning::Shown &shown, size_t index,
                                                  learning::Pieces &pieces) {
    const Candidate &candidate = shown.candidates[index];
    const int consumed = candidate.consumed_raw;
    const int left = static_cast<int>(shown.input.size()) - consumed - candidate.dropped_tail;
    const bool whole = consumed <= 0 || left <= 0;
    if (!starts_with(shown.input, pieces.rest)) pieces.reset();
    if (whole && pieces.parts.empty()) {
        pieces.reset();
        return std::nullopt;
    }
    if (spells_a_word(candidate)) {
        pieces.parts.emplace_back(candidate.key, candidate.word.empty() ? candidate.text : candidate.word);
    } else {
        pieces.spoiled = true;
        pieces.parts.emplace_back();
    }
    if (!whole) {
        pieces.rest = shown.input.substr(static_cast<size_t>(consumed), static_cast<size_t>(left));
        return std::nullopt;
    }
    std::optional<learning::PickedWord> joined;
    if (resources.dictionary) joined = join_pieces(user, *resources.dictionary, pieces, shown.now);
    pieces.reset();
    return joined;
}

bool ranked_by_count(const learning::Shown &shown, const Candidate &candidate,
                     const std::optional<learning::PickedWord> &word) {
    return !shown.grid_slot.empty() && candidate.source == Source::Jianpin && word &&
           learning::counts_as_personal(word->text);
}

} // namespace

int64_t seconds_of(const LocalDateTime &time) {
    const int year = time.month <= 2 ? time.year - 1 : time.year;
    const int era = year / 400;
    const int of_era = year - era * 400;
    const int of_year = (153 * (time.month + (time.month > 2 ? -3 : 9)) + 2) / 5 + time.day - 1;
    const int64_t days = era * int64_t{146097} + of_era * 365 + of_era / 4 - of_era / 100 + of_year - 719468;
    return days * 86400 + time.hour * 3600 + time.minute * 60 + time.second;
}

learning::Shown offered(const std::vector<Candidate> &shown, const Composition &composition,
                        const LocalCandidates &local, const LocalDateTime &time) {
    return {shown, composition.raw(), seconds_of(time), local.kana, local.grid_slot};
}

void Learner::expire(int64_t now) {
    if (user) user->expire(now);
}

void Learner::learn(const SessionOptions &options, const Resources &resources, const learning::Shown &shown,
                    size_t index, bool by_character) {
    if (by_character || !options.learning_enabled || !user) return pieces.reset();
    const Candidate &candidate = shown.candidates[index];
    int64_t ceiling = 0;
    if (candidate.source == Source::Completion && resources.dictionary) {
        ceiling = ceiling_of(*user, *resources.dictionary, candidate.key);
    }
    user->hold();
    std::vector<learning::PickedWord> picked;
    const auto word = learning::personal_word(options.scheme, *user, candidate);
    if (options.mode == InputMode::Chinese) {
        learning::learn_positions(*user, shown, index,
                                  {{options.frequency_mode, options.frequency_linear_step},
                                   options.frequency_trigger_count,
                                   options.quick_phrase_frequency});
    }
    learning::Policy policy =
        learning::policy_for(dictionary_kind_of(candidate),
                             {options.frequency_mode, options.frequency_trigger_count, options.frequency_linear_step},
                             options.japanese_frequency_mode, options.wubi_frequency_mode);
    if (ranked_by_count(shown, candidate, word)) policy.mode = FrequencyMode::Disabled;
    learning::record_selection(*user, shown, index, policy, ceiling);
    const bool stored_sentence =
        candidate.source != Source::Sentence || (word && user->find(DictionaryKind::Pinyin, word->key, word->text));
    if (word && stored_sentence) picked.push_back(*word);
    const auto joined = collect_piece(*user, resources, shown, index, pieces);
    if (joined && traits_of(options.scheme).spells_pinyin) picked.push_back(*joined);
    if (is_sensitive_word(candidate.text)) learning::keep_as_user_word(*user, shown, index);
    learning::count_personal(*user, picked, learning::kPersonalStep);
    user->release();
}

} // namespace pipeline
} // namespace msime
