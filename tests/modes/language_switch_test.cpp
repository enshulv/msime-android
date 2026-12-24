#include "support.h"

static void check_empty(MsimeSession *s) {
    CHECK(msime_composing(s) == 0);
    CHECK(msime_candidate_count(s) == 0);
    CHECK(std::string(msime_preedit(s)).empty());
    CHECK(std::string(msime_raw(s)).empty());
}

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "language_switch");
        MsimeSession *s = fixture.s;
        const int modes[][2] = {{0, 1}, {0, 2}, {1, 0}, {2, 0}, {1, 2}, {2, 1}};
        for (const auto &change : modes) {
            msime_set_mode(s, change[0]);
            type_letters(s, "ni");
            CHECK(msime_composing(s) == 1);
            msime_set_mode(s, change[0]);
            CHECK(std::string(msime_raw(s)) == "ni");
            msime_set_mode(s, change[1]);
            check_empty(s);
        }

        msime_set_mode(s, 0);
        type_letters(s, "ni");
        CHECK(msime_set_option_by_key(s, "android.input_mode", 2) == 1);
        check_empty(s);
    }
    return report();
}
