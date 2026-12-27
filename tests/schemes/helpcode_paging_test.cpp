#include "helpcode_support.h"

int main(int argc, char **argv) {
    Fixture fixture(argc, argv, "helpcode_paging");
    MsimeSession *s = fixture.s;
    const std::string table = write_table("helpcode_paging", kFixtureCodes);
    CHECK(msime_set_helpcode(s, table.c_str()) == 1);
    msime_set_scheme(s, 1);
    msime_set_shuangpin(s, 0);
    turn_on(s, {"helpcode.shuangpin_helpcode"});

    type_keys(s, "aa");
    CHECK(msime_input_paged_helpcode(s, 'e', 0) == 0);
    CHECK(std::string(msime_raw(s)) == "aa");
    turn_on(s, {"helpcode.paging_helpcode_minus_equal"});
    CHECK(msime_input_paged_helpcode(s, 'e', 1) == 0);
    CHECK(msime_input_paged_helpcode(s, 'e', 0) == 1);
    CHECK(top(s) == "阿");
    CHECK(position_of(s, "啊") > 0);
    CHECK(msime_input_paged_helpcode(s, 'K', 0) == 1);
    CHECK(all_candidates(s) == std::vector<std::string>{"阿"});
    CHECK(msime_input_paged_helpcode(s, 'x', 0) == 0);
    CHECK(all_candidates(s) == std::vector<std::string>{"阿"});
    msime_backspace(s);
    msime_backspace(s);
    CHECK(std::string(msime_raw(s)) == "aa");
    CHECK(!has_code(s));

    type_keys(s, "aae");
    CHECK(msime_input_paged_helpcode(s, 'k', 0) == 1);
    CHECK(all_candidates(s) == std::vector<std::string>{"阿"});

    type_keys(s, "n");
    CHECK(msime_input_paged_helpcode(s, 'e', 0) == 0);
    msime_clear(s);
    CHECK(msime_input_paged_helpcode(s, 'e', 0) == 0);

    msime_set_scheme(s, 0);
    type_keys(s, "ayi");
    CHECK(msime_input_paged_helpcode(s, 'e', 0) == 0);
    turn_on(s, {"helpcode.quanpin_helpcode"});
    CHECK(msime_input_paged_helpcode(s, 'e', 0) == 1);
    CHECK(msime_input_paged_helpcode(s, 'n', 0) == 1);
    CHECK(top(s) == "阿姨");
    CHECK(position_of(s, "阿依") < 0);
    CHECK(std::string(msime_commit_raw(s)) == "ayien");

    type_keys(s, "nh");
    CHECK(msime_input_paged_helpcode(s, 'e', 0) == 0);

    const char *const switches[] = {"helpcode.paging_helpcode_minus_equal", "helpcode.paging_helpcode_comma_period",
                                    "helpcode.paging_helpcode_brackets", "helpcode.paging_helpcode_tab",
                                    "helpcode.paging_helpcode_page_up_down"};
    for (int enabled = 0; enabled < 5; ++enabled) {
        for (int key = 0; key < 5; ++key) turn_on(s, {switches[key]}, key == enabled ? 1 : 0);
        for (int group = 0; group < 5; ++group) {
            type_keys(s, "ayi");
            CHECK((msime_input_paged_helpcode(s, 'e', group) == 1) == (group == enabled));
        }
    }
    return report();
}
