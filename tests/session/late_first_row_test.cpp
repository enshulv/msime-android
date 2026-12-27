#include "msime/capi/modes.h"
#include "support.h"

static std::string at(MsimeSession *s, int index) {
    return msime_candidate_text(s, index);
}

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "late_first_row");
        MsimeSession *s = fixture.s;
        for (const char *source : {"cloud", "ai"}) {
            for (int placement : {0, 1}) {
                msime_clear(s);
                type_letters(s, "uuu");
                CHECK(msime_submit_candidate(s, msime_composition_version(s), source, "远端词", "", placement) == 1);
                CHECK(at(s, 0) == "uuu");
                CHECK(at(s, 1) == "远端词");
                CHECK(std::string(msime_space(s)) == "uuu");
            }
        }

        msime_clear(s);
        CHECK(msime_enter_mode(s, 'V') == 1);
        CHECK(msime_candidate_count(s) == 0);
        CHECK(msime_submit_candidate(s, msime_composition_version(s), "cloud", "远端词", "", 0) == 1);
        CHECK(at(s, 0) == "V");
        CHECK(at(s, 1) == "远端词");
        CHECK(std::string(msime_space(s)) == "V");
    }
    return report();
}
