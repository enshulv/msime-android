#pragma once

#include "msime/types/key_landing.h"

#include <string>
#include <string_view>
#include <vector>

namespace msime {

class LandingTrail {
  public:
    void expect(char key, uint8_t odds) { expected_.add(key, odds); }
    void forget_expected() { expected_ = {}; }
    void follow(std::string_view raw);
    std::vector<KeyLanding> under(std::string_view letters) const;

  private:
    std::string letters_;
    std::vector<KeyLanding> landings_;
    KeyLanding expected_;
};

} // namespace msime
