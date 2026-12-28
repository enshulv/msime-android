#pragma once

#include "arrangement/arrangement.h"
#include "composition/composition.h"
#include "msime/options.h"
#include "msime/output.h"
#include "msime/types/input.h"
#include "msime/types/key_result.h"
#include "msime/types/scheme_traits.h"

#include <optional>
#include <string>

namespace msime {
namespace pipeline {

inline bool open_as_typed(Composition &composition, const SessionOptions &options, char letter) {
    const bool starts = composition.empty() && opens_as_written(options.uppercase_literal, options.mode, letter);
    if (starts) composition.open_as_typed();
    return starts;
}

inline bool holds_picks(const SessionOptions &options) {
    return options.mode == InputMode::Chinese && traits_of(options.scheme).spells_pinyin;
}

template <class Typing> std::string take_typed(Typing &typing) {
    std::string typed = typing.release_picks();
    typed += typing.composition().view().literal();
    typing.clear_composition();
    return typed;
}

inline KeyResult typed_after(const std::string &typed, KeyResult result, char key) {
    if (typed.empty()) return result;
    return {true, typed + (result.accepted ? result.committed : std::string(1, key))};
}

template <class Typing> std::string commit_first(Typing &typing) {
    if (!arrangement::leads_with_word(typing.candidates())) return {};
    const auto before = typing.composition_version();
    std::string text = typing.select(0);
    if (text.empty()) text = typing.composition_version() == before ? typing.preedit() : typing.release_picks();
    typing.clear_composition();
    return text;
}

template <class Typing> std::optional<std::string> commit_before(Typing &typing, KeyAction action) {
    if (arrangement::restarts(action, typing.candidates())) return commit_first(typing);
    if (action == KeyAction::CommitFirstAndAppend) return typing.select(0);
    if (action != KeyAction::AcceptAfterCommit) return std::string{};
    if (!arrangement::leads_with_word(typing.candidates())) return std::nullopt;
    const auto before = typing.composition_version();
    std::string word = typing.select(0);
    if (word.empty()) {
        if (typing.composition_version() == before) return std::nullopt;
        word = typing.release_picks();
    }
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
