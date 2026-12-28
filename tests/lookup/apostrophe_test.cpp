#include "support.h"

#include <string>

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "apostrophe");
        MsimeSession *s = fixture.s;
        msime_set_option(s, 10, 0);

        CHECK(msime_input_letter(s, '\'') == 0);
        CHECK(msime_composing(s) == 0);

        type_letters(s, "xi'an");
        CHECK(msime_candidate_count(s) > 0 && std::string(msime_candidate_text(s, 0)) == "西安");
        CHECK(!has_candidate(s, "先"));
        int prefix = -1;
        for (int i = 0; i < msime_candidate_count(s); ++i) {
            if (std::string(msime_candidate_text(s, i)) == "西") prefix = i;
        }
        CHECK(prefix >= 0);
        if (prefix >= 0) {
            CHECK(msime_candidate_consumed(s, prefix) == 3);
            CHECK(std::string(msime_select(s, prefix)).empty());
            CHECK(std::string(msime_picked_text(s)) == "西");
            CHECK(std::string(msime_raw(s)) == "an");
        }

        msime_clear(s);
        type_letters(s, "fan'gan");
        CHECK(msime_candidate_count(s) > 0 && std::string(msime_candidate_text(s, 0)) == "反感");
        msime_clear(s);
        type_letters(s, "fang'an");
        CHECK(msime_candidate_count(s) > 0 && std::string(msime_candidate_text(s, 0)) == "方案");
    }
    return report();
}
