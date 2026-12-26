#include "msime/syllables.h"
#include "schemes/scheme.h"

namespace msime {

namespace {

constexpr size_t kLongestSyllable = 6;

bool cuts_into_prefixes(const std::string &part) {
    std::vector<bool> reached(part.size() + 1, false);
    reached[0] = true;
    for (size_t start = 0; start < part.size(); ++start) {
        if (!reached[start]) continue;
        for (size_t length = 1; length <= kLongestSyllable && start + length <= part.size(); ++length) {
            const std::string piece = part.substr(start, length);
            if (is_complete_syllable(piece) || is_pinyin_prefix(piece)) reached[start + length] = true;
        }
    }
    return reached.back();
}

class QuanpinScheme : public Scheme {
  public:
    SchemeTraits traits() const override { return {true, true, false, true, true, true, true, false, true}; }

    KeyAction letter(const CompositionView &composition, const SessionOptions &, char ch) const override {
        const bool boundary = ch == '\'' && !composition.keys.empty();
        return is_ascii_letter(ch) || boundary ? KeyAction::Accept : KeyAction::Reject;
    }

    std::string preedit(const CompositionView &composition, const HelpcodeSplit &helpcode) const override {
        std::string base = composition.keys;
        if (helpcode.active && base.size() >= helpcode.code.size()) {
            base = base.substr(0, base.size() - helpcode.code.size());
        }
        auto segments = enumerate_segmentations(base, 1);
        std::string shown = !segments.empty() ? join_key(segments.front(), ' ') : base;
        if (helpcode.active) shown += to_upper_ascii(helpcode.code);
        return shown;
    }

    bool completes(const std::string &pinyin, const SessionOptions &) const override {
        return is_complete_pinyin_input(pinyin);
    }

    bool readable(const std::string &pinyin, const SessionOptions &) const override {
        for (const auto &part : split(pinyin, '\'')) {
            if (!cuts_into_prefixes(part)) return false;
        }
        return true;
    }

    std::string full_spelling(const std::string &pinyin, const SessionOptions &) const override { return pinyin; }

    std::vector<Syllable> syllables(const std::string &pinyin, const SessionOptions &) const override {
        std::vector<Syllable> out;
        for (const auto &part : split(pinyin, '\'')) {
            if (part.empty()) continue;
            std::string tail;
            for (const auto &syllable : split_partial_input(part, &tail)) {
                out.push_back({syllable, is_complete_syllable(syllable)});
            }
            if (!tail.empty()) out.push_back({tail, false});
        }
        return out;
    }

    Reading read(const Query &, const std::string &pinyin) const override {
        Reading reading;
        reading.kind = Reading::Kind::Pinyin;
        reading.input = pinyin;
        return reading;
    }
};

} // namespace

std::unique_ptr<Scheme> make_quanpin_scheme() {
    return std::make_unique<QuanpinScheme>();
}

} // namespace msime
