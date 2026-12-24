#include "support.h"

#include "msime/syllables.h"

int main() {
    std::setvbuf(stdout, nullptr, _IONBF, 0);
    // ---------- syllables ----------
    CHECK(msime::is_complete_syllable("ni"));
    CHECK(msime::is_complete_syllable("zhuang"));
    CHECK(!msime::is_complete_syllable("zzz"));
    CHECK(msime::is_complete_pinyin_input("nihaoshijie"));
    {
        auto segs = msime::enumerate_segmentations("xian", 8);
        CHECK(segs.size() >= 2); // xian / xi'an
    }
    CHECK(msime::canonical_umlaut("jv") == "ju");
    CHECK(msime::canonical_umlaut("nue") == "nve");
    return report();
}
