#include "support.h"

static std::string press(MsimeSession *s, char key) {
    return msime_punctuation(s, key);
}

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "punctuation_reset");
        MsimeSession *s = fixture.s;
        CHECK(press(s, '"') == "“");
        CHECK(press(s, '\'') == "‘");
        CHECK(press(s, '<') == "《");
        type_letters(s, "ni");

        msime_reset_punctuation(s);
        CHECK(std::string(msime_raw(s)) == "ni");
        CHECK(press(s, '"') == "“");
        CHECK(press(s, '\'') == "‘");
        CHECK(press(s, '<') == "《");
        msime_reset_punctuation(nullptr);
    }
    return report();
}
