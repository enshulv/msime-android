#include "modes/mode.h"

#include "msime/learning/quick_phrases.h"
#include "msime/utf8.h"

namespace msime {

#define MSIME_MODE(name) std::unique_ptr<Mode> make_##name##_mode();
#include "modes/mode_order.def"
#undef MSIME_MODE

namespace {

bool spells_phrase_code(const ModeContext &context, const CompositionView &composition, char ch) {
    return is_ascii_digit(ch) && context.traits.mixes_english && context.options.mode == InputMode::Chinese &&
           !composition.segmented && context.options.mixed_candidates && context.options.mixed_quick_phrases &&
           context.phrases && !composition.keys.empty() && context.phrases->has_code_starting(composition.keys + ch);
}

} // namespace

ModeSet::ModeSet() {
#define MSIME_MODE(name) modes_.push_back(make_##name##_mode());
#include "modes/mode_order.def"
#undef MSIME_MODE
}

std::optional<KeyAction> ModeSet::key(const ModeContext &context, const CompositionView &composition, char ch) const {
    const auto claimed = first([&](const Mode &mode) { return mode.key(context, composition, ch); });
    if (claimed || !spells_phrase_code(context, composition, ch)) return claimed;
    return KeyAction::Accept;
}

std::optional<size_t> ModeSet::pick(const ModeContext &context, const CompositionView &composition,
                                    const std::vector<Candidate> &candidates, char ch) const {
    return first([&](const Mode &mode) { return mode.pick(context, composition, candidates, ch); });
}

bool ModeSet::releases(const ModeContext &context, const CompositionView &composition, char ch) const {
    for (const auto &mode : modes_) {
        if (mode->releases(context, composition, ch)) return true;
    }
    return false;
}

std::optional<std::string> ModeSet::preedit(const ModeContext &context, const CompositionView &composition) const {
    return first([&](const Mode &mode) { return mode.preedit(context, composition); });
}

std::optional<SpaceAction> ModeSet::space(const ModeContext &context, const CompositionView &composition,
                                          const std::vector<Candidate> &candidates) const {
    return first([&](const Mode &mode) { return mode.space(context, composition, candidates); });
}

std::optional<SpaceAction> ModeSet::enter(const ModeContext &context, const CompositionView &composition,
                                          const std::vector<Candidate> &candidates) const {
    return first([&](const Mode &mode) { return mode.enter(context, composition, candidates); });
}

std::string ModeSet::offered(const ModeContext &context) const {
    std::string letters;
    for (const auto &mode : modes_) {
        if (mode->offered(context)) letters += letter_of(mode->guide());
    }
    return letters;
}

char ModeSet::active(const ModeContext &context, const CompositionView &composition) const {
    for (const auto &mode : modes_) {
        if (mode->engaged(context, composition)) return letter_of(mode->guide());
    }
    return '\0';
}

bool ModeSet::drops(const ModeContext &before, const ModeContext &after, const CompositionView &composition) const {
    for (const auto &mode : modes_) {
        if (mode->engaged(before, composition) && !mode->offered(after)) return true;
    }
    return false;
}

std::optional<std::string> ModeSet::spells_english(const Query &query) const {
    return first([&](const Mode &mode) { return mode.spells_english(query); });
}

bool ModeSet::query(const Query &query, std::vector<Candidate> &out) const {
    for (const auto &mode : modes_) {
        if (mode->query(query, out)) return true;
    }
    return false;
}

} // namespace msime
