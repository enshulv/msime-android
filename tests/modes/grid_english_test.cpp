#include "grid_fixture.h"

#include "msime/capi/english.h"
#include "msime/capi/punctuation.h"

using grid_fixture::list;
using grid_fixture::typed;

int main() {
    {
        grid_fixture::Session session("grid_english", grid_fixture::words_a());
        MsimeSession *s = session.s;
        msime_set_mode(s, 1);

        CHECK_TEXT(typed(s, "653"), "old | older");
        CHECK_TEXT(typed(s, "65"), "ok | old | older");
        CHECK_TEXT(typed(s, "6"), "old | ok | older | ogham");
        CHECK_TEXT(std::string(msime_candidate_source(s, 0)), "english");
        CHECK_TEXT(typed(s, "77"), "QQ");

        CHECK_TEXT(typed(s, "999"), "999");
        CHECK_TEXT(std::string(msime_candidate_source(s, 0)), "raw");

        msime_set_option_by_key(s, "general.cn_en_mixed_input", 0);
        msime_set_option_by_key(s, "android.nine_key_english", 0);
        CHECK_TEXT(typed(s, "653"), "old | older");
        CHECK_TEXT(std::string(msime_preedit(s)), "old");
        CHECK_TEXT(std::string(msime_select(s, 1)), "older ");
        CHECK(msime_composing(s) == 0);

        msime_set_option_by_key(s, "android.chinese_punctuation", 0);
        typed(s, "653");
        CHECK(msime_punctuation_press(s, ',', "", "", 0, 0) == 1);
        CHECK_TEXT(std::string(msime_edit_insert(s)), "old,");
        typed(s, "653");
        CHECK_TEXT(std::string(msime_finish(s)), "old");
        typed(s, "653");
        CHECK_TEXT(std::string(msime_enter(s)), "old");
        CHECK(msime_composing(s) == 0);

        msime_set_grid(s, 1);
        msime_clear(s);
        grid_fixture::type(s, "old");
        CHECK_TEXT(list(s), "old | older");
        msime_clear(s);
        grid_fixture::type(s, "qq");
        CHECK_TEXT(list(s), "QQ");

        msime_set_grid(s, 2);
        msime_clear(s);
        grid_fixture::type(s, msime::grid_encode(msime::KeyGrid::EighteenKey, "ol"));
        CHECK_TEXT(list(s), "old | older");

        msime_set_scheme(s, 0);
        msime_clear(s);
        grid_fixture::type(s, "ol");
        CHECK_TEXT(list(s), "old | older");
        CHECK(msime_input_digit(s, '6') == 0);
    }
    return report();
}
