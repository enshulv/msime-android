#include "support.h"

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "english");
        MsimeSession *s = fixture.s;
        // ---------- english mode ----------
        msime_clear(s);
        msime_set_scheme(s, 0);
        msime_set_mode(s, 1);
        type_letters(s, "hel");
        std::printf("english hel -> %s\n", join_candidates(s, 6).c_str());
        CHECK(msime_candidate_count(s) > 0);
        CHECK(std::string(msime_space(s)) == "hel");
        msime_set_mode(s, 0);
    }
    return report();
}
