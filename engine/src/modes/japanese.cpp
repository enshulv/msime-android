#include "msime/modes/japanese.h"
#include "modes/mode.h"
#include "msime/utf8.h"

namespace msime {

namespace {

class JapaneseMode : public Mode {
  public:
    bool extends(const SessionOptions &options, const SchemeTraits &, const CompositionView &, char ch) const override {
        return options.mode == InputMode::Japanese && ch == '-';
    }

    bool rejects(const SessionOptions &options, char ch) const override {
        return options.mode == InputMode::Japanese && !(is_ascii_letter(ch) || ch == '-' || ch == '\'');
    }

    std::optional<std::string> preedit(const SessionOptions &options,
                                       const CompositionView &composition) const override {
        if (options.mode != InputMode::Japanese) return std::nullopt;
        RomajiResult converted = romaji_to_hiragana(composition.keys);
        return converted.kana + converted.pending;
    }

    std::optional<SpaceAction> space(const SessionOptions &options, const CompositionView &composition,
                                     const std::vector<Candidate> &candidates) const override {
        if (options.mode != InputMode::Japanese) return std::nullopt;
        if (composition.keys.empty()) return SpaceAction::Idle;
        return candidates.empty() ? SpaceAction::CommitRaw : SpaceAction::SelectFirst;
    }

    bool query(const Query &query, std::vector<Candidate> &out) const override {
        if (query.options.mode != InputMode::Japanese) return false;
        const std::string &raw = query.composition.keys;
        const int length = static_cast<int>(raw.size());
        RomajiResult converted = romaji_to_hiragana(raw);
        if (!converted.kana.empty()) {
            out.push_back(Candidate{converted.kana, raw, source::kQuanpin, "平假名", 100.0, length, true, 0, false});
            out.push_back(Candidate{hiragana_to_katakana(converted.kana), raw, source::kQuanpin, "片假名", 90.0, length,
                                    true, 0, false});
        }
        if (!converted.pending.empty()) {
            out.push_back(Candidate{converted.kana + converted.pending, raw, source::kRaw, "罗马音", 50.0, length, true,
                                    0, false});
        }
        if (out.empty()) out.push_back(Candidate{raw, raw, source::kRaw, "", 0.0, length, true, 0, false});
        return true;
    }
};

} // namespace

std::unique_ptr<Mode> make_japanese_mode() {
    return std::make_unique<JapaneseMode>();
}

} // namespace msime
