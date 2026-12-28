#pragma once

#include "arrangement/arrangement.h"
#include "composition/composition.h"
#include "msime/options.h"
#include "msime/output.h"
#include "msime/types/key_result.h"

#include <optional>
#include <string>

namespace msime {
namespace pipeline {

inline bool open_as_typed(Composition &composition, const SessionOptions &options, char letter) {
    const bool starts = composition.empty() && letter >= 'A' && letter <= 'Z' && options.mode == InputMode::Chinese &&
                        options.uppercase_literal;
    if (starts) composition.open_as_typed();
    return starts;
}

template <class Typing> std::string take_typed(Typing &typing) {
    std::string typed = typing.composition().view().literal();
    typing.clear_composition();
    return typed;
}

inline KeyResult typed_after(const std::string &typed, KeyResult result, char key) {
    if (typed.empty()) return result;
    return {true, typed + (result.accepted ? result.committed : std::string(1, key))};
}

template <class Typing> std::string commit_first(Typing &typing) {
    if (!arrangement::leads_with_word(typing.candidates())) return {};
    std::string text = typing.select(0);
    if (text.empty()) text = typing.preedit();
    typing.clear_composition();
    return text;
}

template <class Typing> std::optional<std::string> commit_before(Typing &typing, KeyAction action) {
    if (arrangement::restarts(action, typing.candidates())) return commit_first(typing);
    if (action == KeyAction::CommitFirstAndAppend) return typing.select(0);
    if (action != KeyAction::AcceptAfterCommit) return std::string{};
    if (!arrangement::leads_with_word(typing.candidates())) return std::nullopt;
    std::string word = typing.select(0);
    if (word.empty()) return std::nullopt;
    return word;
}

template <class Typing> std::string commit_after(Typing &typing, KeyAction action, std::string committed) {
    if (action == KeyAction::AcceptAndCommit) return commit_first(typing);
    if (action != KeyAction::AcceptAndCommitIfSole) return committed;
    const std::string word = arrangement::sole_code_word(typing.candidates(), typing.raw());
    committed = typing.template state<ShownText>().of_word(typing.candidates(), word);
    if (!word.empty()) typing.clear_composition();
    return committed;
}

} // namespace pipeline
} // namespace msime
