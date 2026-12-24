#pragma once

#include "msime/output.h"
#include "msime/punctuation.h"

#include <string>
#include <utility>

namespace msime {
namespace pipeline {

PunctuationEdit widened(PunctuationEdit edit, const std::string &committed, const ShownText &shown,
                        const SessionOptions &options);

std::string standalone_mark(PunctuationPolicy &policy, char ascii, const SessionOptions &options);

template <class Typing>
PunctuationEdit type_punctuation(Typing &typing, PunctuationPolicy &policy, const ShownText &shown, char key,
                                 PunctuationContext context) {
    std::string committed;
    context.composing = typing.composing();
    if (context.composing) {
        auto taken = typing.input_letter(key);
        if (taken.accepted) return {{}, std::move(taken.committed), {}, false};
        while (typing.composing()) {
            std::string part = typing.select(0);
            if (part.empty()) part = typing.commit_raw();
            committed += part;
        }
        if (context.before) *context.before += committed;
    }
    return widened(policy.press(key, typing.options(), context), committed, shown, typing.options());
}

} // namespace pipeline
} // namespace msime
