#include "support.h"

#include "msime/schemes/shuangpin.h"

#include <vector>

using Readings = std::vector<std::string>;

int main() {
    const auto &sogou = msime::shuangpin_profile(msime::ShuangpinScheme::Sogou);
    CHECK(msime::shuangpin_encode_syllable(sogou, "lve") == "lt");
    CHECK(msime::shuangpin_encode_syllable(sogou, "nve") == "nt");
    CHECK(msime::shuangpin_decode_pair(sogou, "lt") == Readings{"lve"});
    CHECK(msime::shuangpin_decode_pair(sogou, "nt") == Readings{"nve"});
    CHECK(msime::shuangpin_decode_pair(sogou, "lv") == Readings{"lve"});
    CHECK(msime::shuangpin_decode_pair(sogou, "nv") == Readings{"nve"});
    CHECK(msime::shuangpin_decode_pair(sogou, "gv") == Readings{"gui"});
    CHECK(msime::shuangpin_decode_pair(sogou, "jt") == Readings{"jue"});

    const auto &shoudao = msime::shuangpin_profile(msime::ShuangpinScheme::Shoudao);
    CHECK(msime::shuangpin_encode_syllable(shoudao, "lve") == "lb");
    CHECK(msime::shuangpin_encode_syllable(shoudao, "nve") == "nb");
    CHECK(msime::shuangpin_decode_pair(shoudao, "lb") == Readings{"lve"});
    CHECK(msime::shuangpin_decode_pair(shoudao, "nb") == Readings{"nve"});
    CHECK(msime::shuangpin_decode_pair(shoudao, "ll") == Readings{"lai"});
    CHECK(msime::shuangpin_decode_pair(shoudao, "jl") == Readings{"jue"});

    const auto &microsoft = msime::shuangpin_profile(msime::ShuangpinScheme::Microsoft);
    CHECK(msime::shuangpin_encode_syllable(microsoft, "lve") == "lv");
    return report();
}
