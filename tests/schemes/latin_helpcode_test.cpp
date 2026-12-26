#include "helpcode_support.h"
#include "msime/resources/latin_words.h"

static bool offers_letter_word(MsimeSession *s, const std::string &text) {
    const int at = position_of(s, text);
    return at >= 0 && std::string(msime_candidate_source(s, at)) == "latin";
}

int main(int argc, char **argv) {
    Fixture fixture(argc, argv, "latin_helpcode");
    MsimeSession *s = fixture.s;
    const std::string table = write_table("latin_helpcode", kFixtureCodes);
    CHECK(msime_set_helpcode(s, table.c_str()) == 1);

    msime::latin_words().push_back({"AA测", {"a", "a", "ce"}, false, 1});

    type_keys(s, "aaceA");
    CHECK(!offers_letter_word(s, "AA测"));
    turn_on(s, {"helpcode.quanpin_helpcode"});
    type_keys(s, "aaceA");
    CHECK(offers_letter_word(s, "AA测"));
    type_keys(s, "txu");
    CHECK(offers_letter_word(s, "T恤"));

    msime_set_scheme(s, 1);
    msime_set_shuangpin(s, 0);
    CHECK(msime_set_helpcode(s, table.c_str()) == 1);
    turn_on(s, {"helpcode.shuangpin_helpcode"});
    turn_on(s, {"helpcode.shuangpin_helpcode_direct"}, 0);
    type_keys(s, "aace;a");
    CHECK(offers_letter_word(s, "AA测"));
    type_keys(s, "txu");
    CHECK(offers_letter_word(s, "T恤"));

    return report();
}
