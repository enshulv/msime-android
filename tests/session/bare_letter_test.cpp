#include "support.h"

#include <string>

static std::string text(MsimeSession *s, int index) {
    return msime_candidate_text(s, index);
}

static void enter(MsimeSession *s, const std::string &keys) {
    msime_clear(s);
    type_letters(s, keys);
}

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "bare_letter");
        MsimeSession *s = fixture.s;

        for (const std::string letter : {"i", "u", "v"}) {
            enter(s, letter);
            CHECK(msime_candidate_count(s) >= 1);
            CHECK(text(s, 0) == letter);
            CHECK(std::string(msime_candidate_source(s, 0)) == "raw");
            CHECK(msime_space(s) == letter);
            CHECK(msime_composing(s) == 0);
        }

        msime_set_option_by_key(s, "utility.mixed_candidates", 0);
        enter(s, "u");
        CHECK(text(s, 0) == "u");
        msime_set_option_by_key(s, "utility.mixed_candidates", 1);

        enter(s, "a");
        CHECK(std::string(msime_candidate_source(s, 0)) != "raw");
    }
    return report();
}
