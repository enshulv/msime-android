#include "msime/syllables.h"
#include "schemes/scheme.h"

namespace msime {

namespace {

class QuanpinScheme : public Scheme {
  public:
    bool accepts_letter(const SessionOptions &, char ch) const override { return is_ascii_letter(ch) || ch == '\''; }

    std::string preedit(const std::string &raw, const HelpcodeSplit &helpcode) const override {
        std::string base = raw;
        if (helpcode.active && base.size() >= helpcode.code.size()) {
            base = base.substr(0, base.size() - helpcode.code.size());
        }
        auto segments = enumerate_segmentations(base, 1);
        std::string shown = !segments.empty() ? join_key(segments.front(), ' ') : base;
        if (helpcode.active) shown += to_upper_ascii(helpcode.code);
        return shown;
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
