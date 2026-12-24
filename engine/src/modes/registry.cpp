#include "modes/mode.h"

namespace msime {

ModeSet::ModeSet() {
    modes_.push_back(make_japanese_mode());
    modes_.push_back(make_english_mode());
    modes_.push_back(make_v_mode());
}

bool ModeSet::extends(const SessionOptions &options, const SchemeTraits &traits, const CompositionView &composition,
                      char ch) const {
    for (const auto &mode : modes_) {
        if (mode->extends(options, traits, composition, ch)) return true;
    }
    return false;
}

bool ModeSet::rejects(const SessionOptions &options, char ch) const {
    for (const auto &mode : modes_) {
        if (mode->rejects(options, ch)) return true;
    }
    return false;
}

std::optional<std::string> ModeSet::preedit(const SessionOptions &options, const CompositionView &composition) const {
    for (const auto &mode : modes_) {
        if (auto shown = mode->preedit(options, composition)) return shown;
    }
    return std::nullopt;
}

std::optional<SpaceAction> ModeSet::space(const SessionOptions &options, const CompositionView &composition,
                                          const std::vector<Candidate> &candidates) const {
    for (const auto &mode : modes_) {
        if (auto action = mode->space(options, composition, candidates)) return action;
    }
    return std::nullopt;
}

bool ModeSet::query(const Query &query, std::vector<Candidate> &out) const {
    for (const auto &mode : modes_) {
        if (mode->query(query, out)) return true;
    }
    return false;
}

} // namespace msime
