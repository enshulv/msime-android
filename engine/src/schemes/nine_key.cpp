#include "schemes/scheme.h"

namespace msime {

namespace {

constexpr size_t kMaxNineKeyInput = 48;

class NineKeyScheme : public Scheme {
  public:
    explicit NineKeyScheme(bool takes_digits) : takes_digits_(takes_digits) {}

    bool accepts_digit(const std::string &raw, char) const override {
        return takes_digits_ && raw.size() < kMaxNineKeyInput;
    }

    Reading read(const Query &query, const std::string &) const override {
        Reading reading;
        reading.kind = Reading::Kind::Grid;
        reading.input = query.raw;
        return reading;
    }

  private:
    bool takes_digits_;
};

} // namespace

std::unique_ptr<Scheme> make_nine_key_scheme(bool takes_digits) {
    return std::make_unique<NineKeyScheme>(takes_digits);
}

} // namespace msime
