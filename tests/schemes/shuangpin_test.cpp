#include "support.h"

#include "msime/schemes/shuangpin.h"

int main() {
    std::setvbuf(stdout, nullptr, _IONBF, 0);
    // ---------- shuangpin ----------
    {
        const auto &xiaohe = msime::shuangpin_profile(msime::ShuangpinScheme::Xiaohe);
        CHECK(msime::shuangpin_encode_syllable(xiaohe, "shuang") == "ul");
        CHECK(msime::shuangpin_encode_syllable(xiaohe, "ni") == "ni");
        auto decoded = msime::shuangpin_decode(xiaohe, "nihk");
        CHECK(decoded.complete);
        CHECK(!decoded.readings.empty());
        if (!decoded.readings.empty()) {
            CHECK(decoded.readings.front().size() == 2);
        }
    }
    return report();
}
