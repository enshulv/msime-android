#include "support.h"

#include <string>

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "reload");
        MsimeSession *s = fixture.s;
        const std::string pinyin = fixture.dict_dir + "/pinyin.msd";
        const std::string first = std::string(MSIME_FIXTURE_DIR) + "/english_before.msd";
        const std::string second = std::string(MSIME_FIXTURE_DIR) + "/english_after.msd";

        CHECK(msime_init(s, pinyin.c_str(), first.c_str(), "") == 1);
        msime_set_scheme(s, 2);
        type_digits(s, "779977");
        CHECK(has_candidate(s, "Before"));

        CHECK(msime_init(s, pinyin.c_str(), second.c_str(), "") == 1);
        CHECK(has_candidate(s, "After"));
        CHECK(!has_candidate(s, "Before"));
    }
    return report();
}
