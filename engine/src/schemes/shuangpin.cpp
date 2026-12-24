#include "msime/schemes/shuangpin.h"
#include "schemes/scheme.h"

namespace msime {

namespace {

constexpr int kKeysPerSyllable = 2;

class ShuangpinSchemeInput : public Scheme {
  public:
    bool accepts_letter(const SessionOptions &, char ch) const override { return is_ascii_letter(ch) || ch == ';'; }

    std::string preedit(const std::string &raw, const HelpcodeSplit &helpcode) const override {
        if (!helpcode.active) return raw;
        std::string base = raw;
        if (base.size() >= helpcode.code.size()) base.resize(base.size() - helpcode.code.size());
        return base + to_upper_ascii(helpcode.code);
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
