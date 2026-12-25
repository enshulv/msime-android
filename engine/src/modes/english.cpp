#include "modes/mode.h"

#include <cmath>

namespace msime {

namespace {

constexpr size_t kEnglishModeLimit = 16;

class EnglishMode : public Mode {
  public:
    std::optional<std::string> preedit(const SessionOptions &options, const std::string &raw,
                                       const std::string &display_raw) const override {
        if (options.mode != InputMode::English) return std::nullopt;
        return display_raw.empty() ? raw : display_raw;
    }

    std::optional<SpaceAction> space(const SessionOptions &options, const std::string &raw,
                                     const std::vector<Candidate> &) const override {
        if (options.mode != InputMode::English) return std::nullopt;
        return raw.empty() ? SpaceAction::Idle : SpaceAction::CommitRaw;
    }

    bool query(const Query &query, std::vector<Candidate> &out) const override {
        if (query.options.mode != InputMode::English) return false;
        const std::string &raw = query.raw;
        const int length = static_cast<int>(raw.size());
        const Dictionary *english = query.resources.english;
        if (english && english->loaded()) {
            for (const auto *item : english->lookup_raw_prefix(raw, kEnglishModeLimit)) {
                double score = std::log10(static_cast<double>(item->weight) + 1.0);
                out.push_back(
                    Candidate{item->value, item->key, source::kEnglish, "", score, length, true, item->weight, false});
            }
        }
        if (out.empty()) out.push_back(Candidate{raw, raw, source::kRaw, "", 0.0, length, true, 0, false});
        return true;
    }
};

} // namespace

std::unique_ptr<Mode> make_english_mode() {
    return std::make_unique<EnglishMode>();
}

} // namespace msime
