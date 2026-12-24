#include "schemes/scheme.h"

namespace msime {

namespace {

class WubiScheme : public Scheme {
  public:
    bool ranks_lookup() const override { return false; }

    Reading read(const Query &query, const std::string &) const override {
        Reading reading;
        reading.kind = Reading::Kind::Code;
        reading.input = query.raw;
        return reading;
    }
};

} // namespace

std::unique_ptr<Scheme> make_wubi_scheme() {
    return std::make_unique<WubiScheme>();
}

} // namespace msime
