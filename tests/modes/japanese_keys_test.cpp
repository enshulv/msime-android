#include "support.h"

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "japanese_keys");
        MsimeSession *s = fixture.s;
        msime_set_mode(s, 2);

        type_letters(s, "ko");
        CHECK(msime_input_letter(s, '-') == 1);
        CHECK(std::string(msime_preedit(s)) == "こー");
        CHECK(has_candidate(s, "コー"));

        msime_clear(s);
        CHECK(msime_input_letter(s, '-') == 1);
        CHECK(has_candidate(s, "ー"));

        msime_clear(s);
        type_letters(s, "kon'ya");
        CHECK(std::string(msime_preedit(s)) == "こんや");

        msime_clear(s);
        msime_set_mode(s, 0);
        CHECK(msime_input_letter(s, '-') == 0);
        CHECK(msime_composing(s) == 0);
    }
    return report();
}
