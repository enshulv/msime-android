#include "support.h"

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "shuangpin_switch");
        MsimeSession *s = fixture.s;
        msime_set_scheme(s, 1);
        type_letters(s, "nihc");
        const unsigned long long before = msime_composition_version(s);
        msime_set_shuangpin(s, 1);
        CHECK(std::string(msime_raw(s)).empty());
        CHECK(msime_candidate_count(s) == 0);
        CHECK(msime_composition_version(s) > before);
        type_letters(s, "ni");
        msime_set_shuangpin(s, 1);
        CHECK(std::string(msime_raw(s)) == "ni");
    }
    return report();
}
