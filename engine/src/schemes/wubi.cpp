#include "schemes/scheme.h"

namespace msime {

namespace {

constexpr size_t kCodeLength = 4;
constexpr size_t kMixedLimit = 32;

class WubiScheme : public Scheme {
  public:
    SchemeTraits traits() const override { return {false, false, false, false, true, false, false, false, false}; }

    KeyAction letter(const CompositionView &composition, const SessionOptions &options, char ch) const override {
        if (!is_ascii_letter(ch)) return KeyAction::Reject;
        const std::string &keys = composition.keys;
        const bool mixed = options.wubi_mixed_pinyin;
        if (mixed && keys.size() >= kMixedLimit) return KeyAction::CommitAndRestart;
        if (composition.segmented || keys.find('z') != std::string::npos) return KeyAction::Accept;
        if (keys.size() == kCodeLength && (!mixed || options.wubi_fifth_code_top_commit)) {
            return KeyAction::CommitCodeAndRestart;
        }
        if (keys.size() + 1 == kCodeLength && options.wubi_four_code_auto_commit && ch != 'z' && ch != 'Z') {
            return KeyAction::AcceptAndCommitIfSole;
        }
        return KeyAction::Accept;
    }

    bool ranks_lookup() const override { return false; }

    Reading read(const Query &query, const std::string &) const override {
        const std::string &keys = query.composition.keys;
        Reading reading;
        reading.kind = Reading::Kind::Code;
        reading.input = keys;
        reading.wildcard = query.options.wubi_z_mode == WubiZMode::Wildcard && keys.find('z') != std::string::npos;
        reading.with_pinyin = query.options.wubi_mixed_pinyin;
        reading.pinyin_first = reading.with_pinyin && reading.wildcard;
        return reading;
    }
};

} // namespace

std::unique_ptr<Scheme> make_wubi_scheme() {
    return std::make_unique<WubiScheme>();
}

} // namespace msime
