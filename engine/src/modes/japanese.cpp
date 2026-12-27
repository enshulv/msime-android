#include "modes/mode.h"
#include "msime/utf8.h"
#include "query/japanese_input.h"

namespace msime {

namespace {

constexpr size_t kLongestComposition = 64;

class JapaneseMode : public Mode {
  public:
    std::optional<KeyAction> key(const ModeContext &context, const CompositionView &composition,
                                 char ch) const override {
        const bool japanese = japanese_prefix(context.options, composition).has_value();
        if ((!japanese && !temporary_chinese(context.options, composition)) || is_ascii_digit(ch)) return std::nullopt;
        const bool spelled = is_ascii_letter(ch) || ch == '\'' || (japanese && ch == '-');
        if (!spelled) return KeyAction::Reject;
        if (is_ascii_letter(ch) && composition.keys.size() >= kLongestComposition) return KeyAction::CommitAndRestart;
        return KeyAction::Accept;
    }

    std::optional<std::string> preedit(const ModeContext &context, const CompositionView &composition) const override {
        if (const auto prefix = japanese_prefix(context.options, composition)) {
            return japanese_preedit(context.options, composition, *prefix, context.options.japanese_inline_style);
        }
        if (!temporary_chinese(context.options, composition)) return std::nullopt;
        return std::string(composition.chosen) + composition.literal();
    }

    std::optional<SpaceAction> space(const ModeContext &context, const CompositionView &composition,
                                     const std::vector<Candidate> &candidates) const override {
        if (!japanese_hold(context.options, composition)) return std::nullopt;
        if (composition.keys.empty()) return SpaceAction::Idle;
        return candidates.empty() ? SpaceAction::CommitRaw : SpaceAction::SelectFirst;
    }

    std::optional<SpaceAction> enter(const ModeContext &context, const CompositionView &composition,
                                     const std::vector<Candidate> &) const override {
        if (!japanese_hold(context.options, composition) || composition.keys.empty()) return std::nullopt;
        return SpaceAction::CommitRaw;
    }

    Guide guide() const override { return Guide::Japanese; }

    bool offered(const ModeContext &context) const override {
        if (!context.options.r_mode) return false;
        if (context.options.mode == InputMode::Japanese) return true;
        return context.options.mode == InputMode::Chinese && context.traits.letter_modes;
    }

    bool engaged(const ModeContext &context, const CompositionView &composition) const override {
        const auto prefix = japanese_prefix(context.options, composition);
        return (prefix && *prefix > 0) || temporary_chinese(context.options, composition);
    }

    bool query(const Query &, std::vector<Candidate> &) const override { return false; }
};

} // namespace

std::unique_ptr<Mode> make_japanese_mode() {
    return std::make_unique<JapaneseMode>();
}

} // namespace msime
