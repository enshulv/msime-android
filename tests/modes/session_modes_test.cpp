#include "support.h"

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "session_modes");
        MsimeSession *s = fixture.s;
        // v mode
        msime_clear(s);
        type_letters(s, "v1+2*3");
        std::printf("v1+2*3 -> %s\n", join_candidates(s, 4).c_str());
        CHECK(std::string(msime_candidate_text(s, 0)) == "7");
    }
    return report();
}
