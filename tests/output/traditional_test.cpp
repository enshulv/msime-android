#include "support.h"

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "traditional");
        MsimeSession *s = fixture.s;
        // ---------- traditional ----------
        msime_clear(s);
        msime_set_option(s, 13, 1);
        type_letters(s, "women");
        std::printf("women (traditional) -> %s\n", join_candidates(s, 4).c_str());
        CHECK(std::string(msime_select(s, 0)) == "我們");
        msime_clear(s);
        type_letters(s, "zhongguo");
        CHECK(std::string(msime_select(s, 0)) == "中國");
        msime_set_option(s, 13, 0);
    }
    return report();
}
