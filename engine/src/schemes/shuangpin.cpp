#include "msime/shuangpin/tables.h"
#include "msime/syllables.h"
#include "schemes/scheme.h"

namespace msime {

namespace {

constexpr int kKeysPerSyllable = 2;
class ShuangpinSchemeInput : public Scheme {
  public:
    SchemeTraits traits() const override { return {true, true, false, true, true, true, false, true, true}; }

    KeyAction letter(const CompositionView &, const SessionOptions &, char ch) const override {
        return is_ascii_letter(ch) || ch == ';' ? KeyAction::Accept : KeyAction::Reject;
    }

    std::string preedit(const CompositionView &composition, const HelpcodeSplit &helpcode) const override {
        if (!helpcode.active) return composition.keys;
        std::string base = composition.keys;
        if (base.size() >= helpcode.code.size()) base.resize(base.size() - helpcode.code.size());
        return base + to_upper_ascii(helpcode.code);
    }

    bool completes(const std::string &pinyin, const SessionOptions &options) const override {
        const ShuangpinDecode decoded = shuangpin_decode(shuangpin_profile(options.shuangpin), pinyin);
        return decoded.complete && !decoded.readings.empty() && !decoded.readings.front().empty();
    }

    bool readable(const std::string &pinyin, const SessionOptions &options) const override {
        const ShuangpinProfile &profile = shuangpin_profile(options.shuangpin);
        const ShuangpinDecode decoded = shuangpin_decode(profile, pinyin);
        if (decoded.readings.empty()) return false;
        if (decoded.partial_key.empty()) return true;
        if (is_pinyin_prefix(decoded.partial_key)) return true;
        for (const auto &[name, key] : profile.initials) {
            if (key == decoded.partial_key) return true;
        }
        return false;
    }

    std::string full_spelling(const std::string &pinyin, const SessionOptions &options) const override {
        const ShuangpinDecode decoded = shuangpin_decode(shuangpin_profile(options.shuangpin), pinyin);
        if (!decoded.complete || decoded.readings.empty()) return {};
        std::string out;
        for (const auto &syllable : decoded.readings.front()) out += syllable;
        return out;
    }

    std::vector<Syllable> syllables(const std::string &pinyin, const SessionOptions &options) const override {
        const ShuangpinProfile &profile = shuangpin_profile(options.shuangpin);
        const ShuangpinDecode decoded = shuangpin_decode(profile, pinyin);
        std::vector<Syllable> out;
        if (!decoded.readings.empty()) {
            for (const auto &syllable : decoded.readings.front()) out.push_back({syllable, true});
        }
        if (decoded.partial_key.empty()) return out;
        std::string initial = decoded.partial_key;
        for (const auto &[name, key] : profile.initials) {
            if (key == decoded.partial_key && name.size() > 1) initial = name;
        }
        out.push_back({initial, false});
        return out;
    }

    Reading read(const Query &query, const std::string &pinyin) const override {
        ShuangpinDecode decoded = shuangpin_decode(shuangpin_profile(query.options.shuangpin), pinyin);
        Reading reading;
        if (decoded.readings.empty() && decoded.partial_key.empty()) return reading;
        reading.kind = Reading::Kind::Syllables;
        reading.syllables = std::move(decoded.readings);
        reading.partial = std::move(decoded.partial_key);
        reading.keys_per_syllable = kKeysPerSyllable;
        return reading;
    }
};

} // namespace

std::unique_ptr<Scheme> make_shuangpin_scheme() {
    return std::make_unique<ShuangpinSchemeInput>();
}

} // namespace msime
