#include "helpcode_support.h"

namespace {

std::string lines_of(MsimeSession *session, const char *keys) {
    msime_clear(session);
    for (const char *key = keys; *key; ++key) msime_input_letter_as_typed(session, *key);
    std::string out = has_code(session) ? "code " : "";
    out += std::string(msime_preedit(session)) + " " + msime_preedit_split(session);
    out += std::string(" ") + msime_preedit_full(session);
    return out;
}

} // namespace

int main(int argc, char **argv) {
    Fixture fixture(argc, argv, "helpcode_direct");
    MsimeSession *s = fixture.s;
    const std::string table = write_table("helpcode_direct", kFixtureCodes);
    msime_set_scheme(s, 1);
    msime_set_shuangpin(s, 0);
    CHECK(msime_set_helpcode(s, table.c_str()) == 1);

    type_keys(s, "uiui");
    const std::vector<std::string> plain = all_candidates(s);
    turn_on(s, {"helpcode.shuangpin_direct_helpcode"});
    type_keys(s, "uiui");
    CHECK(all_candidates(s) == plain);
    CHECK(!has_code(s));

    type_keys(s, "uia");
    CHECK(position_of(s, "事") >= 0);
    CHECK(position_of(s, "世") >= 0);
    CHECK(position_of(s, "是") < 0);
    CHECK(position_of(s, "时") < 0);
    CHECK(has_code(s));
    msime_backspace(s);
    CHECK(position_of(s, "是") >= 0);

    CHECK(lines_of(s, "UIA") == "code UIA UIA UIA");
    CHECK(lines_of(s, "UiA") == "code UiA UiA UiA");
    msime_clear(s);
    for (const char key : std::string("UIAUI")) {
        msime_input_letter_as_typed(s, key);
        CHECK(std::string(msime_preedit(s)).find_first_of("abcdefghijklmnopqrstuvwxyz \'") == std::string::npos);
    }
    CHECK(lines_of(s, "uiA") == "code uiA uiA shiA");

    type_keys(s, "uio");
    CHECK(position_of(s, "是") >= 0);
    CHECK(position_of(s, "时") >= 0);
    CHECK(position_of(s, "事") < 0);
    type_keys(s, "uiop");
    CHECK(top(s) == "是");
    type_keys(s, "uioc");
    CHECK(top(s) == "时");

    type_keys(s, "uiaa");
    CHECK(msime_reading_count(s) == 2);
    CHECK(!has_code(s));
    type_keys(s, "uiaa/");
    CHECK(all_candidates(s) == std::vector<std::string>{"事"});

    type_keys(s, "uiauib");
    CHECK(position_of(s, "事实") >= 0);
    CHECK(std::string(msime_select(s, position_of(s, "事"))).empty());
    CHECK(std::string(msime_picked_text(s)) == "事");
    CHECK(std::string(msime_raw(s)) == "uib");
    CHECK(position_of(s, "实") >= 0);
    CHECK(position_of(s, "是") < 0);

    type_keys(s, "ui");
    CHECK(msime_input_letter(s, '/') == 0);
    type_keys(s, "uia");
    CHECK(msime_input_letter(s, '/') == 0);

    msime_set_shuangpin(s, 3);
    type_keys(s, "uiax");
    CHECK(msime_input_letter(s, ';') == 1);
    CHECK(std::string(msime_raw(s)) == "uiax;");
    CHECK(msime_shuangpin_takes_semicolon(s) == 1);
    msime_set_shuangpin(s, 0);
    CHECK(msime_shuangpin_takes_semicolon(s) == 0);

    turn_on(s, {"helpcode.shuangpin_direct_helpcode_uppercase"});
    type_keys(s, "uiaA");
    CHECK(word_candidates(s) == std::vector<std::string>{"事"});
    type_keys(s, "uiAA");
    CHECK(top(s) == "事");
    CHECK(position_of(s, "是啊") == 1);
    type_keys(s, "niRE");
    CHECK(top(s) == "你");
    CHECK(has_code(s));
    type_keys(s, "niREhc");
    CHECK(top(s) == "你好");
    CHECK(position_of(s, "你热好") > 0);
    turn_on(s, {"helpcode.shuangpin_direct_helpcode_uppercase"}, 0);

    type_keys(s, "nih");
    CHECK(position_of(s, "你好") >= 0);

    type_keys(s, "uiauiq");
    CHECK(msime_input_letter(s, '`') == 0);
    turn_on(s, {"helpcode.shuangpin_direct_helpcode_end_trigger", "helpcode.shuangpin_helpcode_trigger_backtick"});
    type_keys(s, "uiui");
    const std::vector<std::string> both = all_candidates(s);
    type_keys(s, "uiauiq`");
    CHECK(std::string(msime_preedit(s)) == "uiui`");
    CHECK(all_candidates(s) == both);
    CHECK(msime_input_letter(s, 'a') == 1);
    CHECK(std::string(msime_preedit(s)) == "uiui`a");
    CHECK(has_code(s));
    msime_backspace(s);
    msime_backspace(s);
    CHECK(std::string(msime_preedit(s)) == "uiauiq");

    CHECK(msime_set_helpcode(s, "") == 0);
    type_keys(s, "uia");
    CHECK(!has_code(s));
    return report();
}
