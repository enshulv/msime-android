#pragma once

#include "composition/composition.h"
#include "msime/kana.h"
#include "msime/options.h"
#include "msime/types/candidate.h"
#include "query/japanese_input.h"

#include <algorithm>
#include <optional>
#include <string>

namespace msime {
namespace pipeline {

inline void drop_added_space(std::string &committed, const std::string &word) {
    if (!committed.empty() && committed.back() == ' ' && (word.empty() || word.back() != ' ')) committed.pop_back();
}

template <class Typing> std::optional<std::string> take_candidate(Typing &typing, size_t index) {
    const size_t count = typing.candidates().size();
    if (!count) return std::nullopt;
    index = std::min(index, count - 1);
    const std::string word = typing.candidates()[index].text;
    const auto before = typing.composition_version();
    std::string part = typing.select(index);
    if (part.empty() && typing.composition_version() == before) return std::nullopt;
    drop_added_space(part, word);
    return part;
}

template <class Typing> std::string finish_english_composition(Typing &typing, size_t highlight) {
    std::string committed;
    if (highlight) committed = take_candidate(typing, highlight).value_or(std::string{});
    if (typing.composing()) committed += typing.commit_raw();
    return committed;
}

template <class Typing> std::string finish_japanese_composition(Typing &typing, size_t highlight) {
    const auto unread = [&typing] {
        const auto view = typing.composition().view();
        return view.literal().substr(japanese_prefix(typing.options(), view).value_or(0));
    };
    if (typing.composition().view().chosen.empty() && unread().find_first_not_of('\'') == std::string::npos) {
        typing.clear_composition();
        return {};
    }
    std::string committed = take_candidate(typing, highlight).value_or(std::string{});
    if (!typing.composing()) return committed;
    const RomajiResult rest = romaji_to_hiragana(unread());
    committed += std::string(typing.composition().view().chosen) + rest.kana + rest.pending;
    typing.clear_composition();
    return committed;
}

template <class Typing> std::string finish_word_by_word(Typing &typing, size_t highlight) {
    std::string committed;
    while (typing.composing()) {
        const auto &offered = typing.candidates();
        if (!highlight && !offered.empty() && offered.front().source == source::kRaw) {
            std::string typed = typing.space();
            drop_added_space(typed, {});
            committed += typed;
            break;
        }
        const auto part = take_candidate(typing, highlight);
        if (!part) break;
        committed += *part;
        highlight = 0;
    }
    if (typing.composing()) committed += typing.commit_raw();
    return committed;
}

template <class Typing> std::string finish_composition(Typing &typing, size_t highlight = 0) {
    if (!typing.composing()) return {};
    const auto &options = typing.options();
    if (options.mode == InputMode::English) return finish_english_composition(typing, highlight);
    if (options.mode == InputMode::Chinese && options.scheme == InputScheme::Zhuyin) return typing.commit_raw();
    if (japanese_prefix(options, typing.composition().view())) return finish_japanese_composition(typing, highlight);
    return finish_word_by_word(typing, highlight);
}

} // namespace pipeline
} // namespace msime
