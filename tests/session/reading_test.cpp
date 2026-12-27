#include "msime/capi/modes.h"
#include "support.h"

static std::string reading(MsimeSession *s) {
    std::string out;
    const int count = msime_reading_count(s);
    for (int i = 0; i < count; ++i) {
        if (i) out += ' ';
        out += msime_reading_syllable(s, i);
        if (!msime_reading_syllable_complete(s, i)) out += '?';
    }
    return out;
}

static std::string typed(MsimeSession *s, const char *keys) {
    msime_clear(s);
    type_letters(s, keys);
    return reading(s);
}

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "reading");
        MsimeSession *s = fixture.s;

        CHECK(reading(s).empty());
        CHECK(typed(s, "nihao") == "ni hao");
        CHECK(typed(s, "qi'e'huan") == "qi e huan");
        CHECK(typed(s, "nvedai") == "nve dai");
        CHECK(typed(s, "nih") == "ni h?");
        CHECK(msime_reading_has_helpcode(s) == 0);
        CHECK(msime_reading_taken_by_mode(s) == 0);
        CHECK(typed(s, "v12").empty());
        CHECK(msime_reading_taken_by_mode(s) == 1);

        msime_set_scheme(s, 1);
        CHECK(typed(s, "nihc") == "ni hao");
        CHECK(typed(s, "nih") == "ni h?");
        CHECK(typed(s, "niv") == "ni zh?");

        CHECK(msime_set_helpcode(s, (fixture.dict_dir + "/../helpcode/ziranma.txt").c_str()) == 1);
        CHECK(msime_set_option_by_key(s, "helpcode.quanpin_helpcode", 1) == 1);
        CHECK(msime_set_option_by_key(s, "helpcode.shuangpin_helpcode", 1) == 1);
        CHECK(typed(s, "nihcE") == "ni hao");
        CHECK(msime_reading_has_helpcode(s) == 1);

        msime_set_scheme(s, 3);
        CHECK(typed(s, "ggtt").empty());
        msime_set_scheme(s, 0);

        for (char letter = 'A'; letter <= 'Z'; ++letter) {
            msime_clear(s);
            if (!msime_enter_mode(s, letter)) continue;
            CHECK(msime_reading_taken_by_mode(s) == 0 || msime_active_mode(s) != 0);
            typed(s, "a");
            CHECK(msime_reading_taken_by_mode(s) == 0 || msime_active_mode(s) != 0);
        }
        msime_clear(s);

        msime_set_mode(s, 2);
        CHECK(typed(s, "nihon").empty());
        CHECK(msime_reading_taken_by_mode(s) == 1);
    }
    return report();
}
