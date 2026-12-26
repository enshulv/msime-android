#include "support.h"

static bool bumped(MsimeSession *s, unsigned long long &last) {
    const unsigned long long now = msime_composition_version(s);
    const bool moved = now > last;
    last = now;
    return moved;
}

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "version");
        MsimeSession *s = fixture.s;
        unsigned long long last = msime_composition_version(s);

        msime_input_letter(s, 'n');
        CHECK(bumped(s, last));
        CHECK(msime_input_letter(s, '1') == 0);
        CHECK(!bumped(s, last));
        msime_backspace(s);
        CHECK(bumped(s, last));
        CHECK(msime_backspace(s) == 0);
        CHECK(!bumped(s, last));
        msime_set_raw(s, "NiHao");
        CHECK(bumped(s, last));
        CHECK(std::string(msime_raw(s)) == "nihao");
        msime_clear(s);
        CHECK(bumped(s, last));
        type_letters(s, "nihao");
        bumped(s, last);
        msime_commit_raw(s);
        CHECK(bumped(s, last));
        msime_set_scheme(s, 1);
        CHECK(bumped(s, last));
        msime_set_shuangpin(s, 1);
        CHECK(bumped(s, last));
        msime_set_grid(s, 1);
        CHECK(bumped(s, last));
        msime_set_mode(s, 1);
        CHECK(bumped(s, last));
        msime_set_option(s, 12, 1);
        CHECK(!bumped(s, last));
    }
    return report();
}
