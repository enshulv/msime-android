#include "modes/mode.h"

#include "learning/english_words.h"
#include "msime/utf8.h"

namespace msime {

namespace {

Candidate word_candidate(const std::string &text, const std::string &key, int32_t weight, int consumed) {
    Candidate candidate;
    candidate.text = text;
    candidate.key = key;
    candidate.source = source::kEnglish;
    candidate.consumed_raw = consumed;
    candidate.weight = weight;
    return candidate;
}

class EnglishMode : public Mode {
  public:
    std::optional<KeyAction> key(const ModeContext &context, const CompositionView &, char ch) const override {
        if (context.options.mode != InputMode::English || context.traits.grid_english || ch != '\'')
            return std::nullopt;
        return KeyAction::Reject;
    }

    std::optional<std::string> preedit(const ModeContext &context, const CompositionView &composition) const override {
        if (context.options.mode != InputMode::English) return std::nullopt;
        return composition.literal();
    }

    std::optional<SpaceAction> space(const ModeContext &context, const CompositionView &composition,
                                     const std::vector<Candidate> &candidates) const override {
        if (context.options.mode != InputMode::English) return std::nullopt;
        if (composition.keys.empty()) return SpaceAction::Idle;
        return context.traits.grid_english && !candidates.empty() ? SpaceAction::SelectFirst : SpaceAction::CommitRaw;
    }

    std::optional<SpaceAction> enter(const ModeContext &context, const CompositionView &composition,
                                     const std::vector<Candidate> &) const override {
        if (context.options.mode != InputMode::English || composition.keys.empty()) return std::nullopt;
        return SpaceAction::CommitRaw;
    }

    bool query(const Query &query, std::vector<Candidate> &out) const override {
        if (query.options.mode != InputMode::English) return false;
        const std::string &raw = query.composition.keys;
        const int length = static_cast<int>(raw.size());
        const Dictionary *english = query.resources.english;
        if (english && english->loaded()) {
            for (const auto *item : english->lookup_raw_prefix(raw, english->size())) {
                out.push_back(word_candidate(item->value, item->key, item->weight, length));
            }
        }
        if (query.resources.user) {
            for (const auto &word : learning::english_words(*query.resources.user, raw)) {
                out.push_back(word_candidate(word, to_lower_ascii(word), 0, length));
                out.back().is_user = true;
            }
        }
        return true;
    }
};

} // namespace

std::unique_ptr<Mode> make_english_mode() {
    return std::make_unique<EnglishMode>();
}

} // namespace msime
