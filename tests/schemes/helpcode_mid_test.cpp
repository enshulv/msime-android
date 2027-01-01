#include "helpcode_support.h"

int main(int argc, char **argv) {
    Fixture fixture(argc, argv, "helpcode_mid");
    MsimeSession *s = fixture.s;
    const std::string table = write_table("helpcode_mid", kFixtureCodes);
    msime_set_scheme(s, 1);
    msime_set_shuangpin(s, 0);
    CHECK(msime_set_helpcode(s, table.c_str()) == 1);
    turn_on(s, {"helpcode.shuangpin_mid_sentence_helpcode"});

    type_keys(s, "ni`fhc");
    CHECK(position_of(s, "拟好") >= 0);
    CHECK(position_of(s, "你好") < 0);
    CHECK(msime_reading_count(s) == 2);
    CHECK(has_code(s));
    CHECK(std::string(msime_preedit(s)) == "ni`fhc");
    CHECK(std::string(msime_preedit_full(s)) == "ni`f'hao");
    CHECK(std::string(msime_preedit_split(s)) == "ni`f'hc");

    for (const char *keys : {"ni`rhc", "ni`rEhc"}) {
        type_keys(s, keys);
        CHECK(position_of(s, "你好") >= 0);
        CHECK(position_of(s, "你号") >= 0);
        CHECK(position_of(s, "泥蒿") < 0);
    }
    type_keys(s, "ni`rXhc");
    CHECK(position_of(s, "你好") < 0);
    CHECK(position_of(s, "你号") < 0);
    CHECK(position_of(s, "你") < 0);

    type_keys(s, "nihc`k");
    CHECK(position_of(s, "你号") >= 0);
    CHECK(position_of(s, "你好") < 0);
    CHECK(position_of(s, "你") >= 0);

    type_keys(s, "ni`rhc`n");
    CHECK(position_of(s, "你好") >= 0);
    CHECK(position_of(s, "你号") < 0);

    type_keys(s, "ni`fhc");
    CHECK(position_of(s, "泥") < 0);
    CHECK(std::string(msime_select(s, position_of(s, "拟"))).empty());
    CHECK(std::string(msime_picked_text(s)) == "拟");
    CHECK(std::string(msime_raw(s)) == "hc");
    CHECK(!has_code(s));

    type_keys(s, "nihc`k");
    CHECK(std::string(msime_select(s, position_of(s, "你"))).empty());
    CHECK(std::string(msime_picked_text(s)) == "你");
    CHECK(std::string(msime_raw(s)) == "hc`k");
    CHECK(position_of(s, "号") >= 0);
    CHECK(position_of(s, "好") < 0);

    type_keys(s, "ni`");
    CHECK(!has_code(s));
    CHECK(position_of(s, "泥") >= 0);

    for (const char *keys : {"ni`", "ni`r", "ni`rE"}) {
        type_keys(s, keys);
        CHECK(msime_input_letter(s, '`') == 0);
    }

    type_keys(s, "n");
    CHECK(msime_input_letter(s, '`') == 0);
    type_keys(s, "nihc");
    CHECK(msime_input_letter(s, ';') == 0);

    type_keys(s, "niFhc");
    CHECK(!has_code(s));
    turn_on(s, {"helpcode.shuangpin_helpcode"});
    type_keys(s, "ni`fh");
    CHECK(position_of(s, "拟") >= 0);
    CHECK(std::string(msime_select(s, position_of(s, "拟"))).empty());
    CHECK(std::string(msime_raw(s)) == "h");
    type_keys(s, "ni`rhK");
    CHECK(position_of(s, "你") >= 0);
    turn_on(s, {"helpcode.shuangpin_helpcode"}, 0);

    turn_on(s, {"helpcode.shuangpin_mid_sentence_helpcode_uppercase"});
    type_keys(s, "niFhc");
    CHECK(position_of(s, "拟好") >= 0);
    CHECK(position_of(s, "你好") < 0);

    turn_on(s, {"helpcode.shuangpin_mid_sentence_helpcode_semicolon"});
    type_keys(s, "ni;fhc");
    CHECK(position_of(s, "拟好") >= 0);
    CHECK(position_of(s, "你好") < 0);

    type_keys(s, "ni`fhc");
    msime_backspace(s);
    msime_backspace(s);
    msime_backspace(s);
    CHECK(std::string(msime_raw(s)) == "ni`");
    msime_backspace(s);
    CHECK(std::string(msime_raw(s)) == "ni");

    turn_on(s, {"helpcode.shuangpin_mid_sentence_helpcode_uppercase"}, 0);
    turn_on(s, {"helpcode.shuangpin_helpcode"});
    type_keys(s, "ni`fhcZ");
    CHECK(position_of(s, "拟好") >= 0);
    turn_on(s, {"helpcode.shuangpin_helpcode_direct", "helpcode.shuangpin_mid_sentence_helpcode_semicolon"}, 0);
    type_keys(s, "ni`r");
    CHECK(msime_input_letter(s, ';') == 0);
    type_keys(s, "ni`rhc;k");
    CHECK(before(s, "你号", "你好"));
    return report();
}
