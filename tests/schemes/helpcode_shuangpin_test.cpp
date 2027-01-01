#include "helpcode_support.h"

int main(int argc, char **argv) {
    Fixture fixture(argc, argv, "helpcode_shuangpin");
    MsimeSession *s = fixture.s;
    const std::string table = write_table("helpcode_shuangpin", kFixtureCodes);
    msime_set_scheme(s, 1);
    msime_set_shuangpin(s, 0);
    CHECK(msime_set_helpcode(s, table.c_str()) == 1);

    type_keys(s, "aaE");
    CHECK(!has_code(s));
    turn_on(s, {"helpcode.shuangpin_helpcode"});

    type_keys(s, "aaE");
    CHECK(top(s) == "阿");
    CHECK(before(s, "阿", "啊"));
    type_keys(s, "aak");
    CHECK(before(s, "啊", "阿"));
    CHECK(before(s, "呵", "阿"));
    type_keys(s, "aaK");
    CHECK(before(s, "阿", "啊"));
    CHECK(before(s, "呵", "啊"));
    type_keys(s, "aaek");
    CHECK(!has_code(s));
    for (const char *keys : {"aaeK", "aaKe", "aaKE"}) {
        type_keys(s, keys);
        CHECK(all_candidates(s) == std::vector<std::string>{"阿"});
    }

    type_keys(s, "aayir");
    CHECK(before(s, "阿依", "阿姨"));
    CHECK(before(s, "阿以", "阿姨"));
    type_keys(s, "aayiN");
    CHECK(top(s) == "阿姨");
    for (const char *keys : {"aayieN", "aayiNe", "aayiNE"}) {
        type_keys(s, keys);
        CHECK(top(s) == "阿姨");
        CHECK(position_of(s, "阿依") < 0);
    }
    type_keys(s, "aayieK");
    CHECK(all_candidates(s) == std::vector<std::string>{"阿"});
    CHECK(std::string(msime_select(s, 0)).empty());
    CHECK(std::string(msime_picked_text(s)) == "阿");
    CHECK(std::string(msime_raw(s)) == "yi");

    type_keys(s, "nihc");
    CHECK(!has_code(s));
    CHECK(top(s) == "你好");

    type_keys(s, "aae");
    CHECK(std::string(msime_select(s, static_cast<size_t>(position_of(s, "阿")))) == "阿");
    CHECK(msime_composing(s) == 0);

    type_keys(s, "nihcm");
    CHECK(position_of(s, "你好") >= 0);
    CHECK(std::string(msime_select(s, position_of(s, "你好"))) == "你好");
    CHECK(msime_composing(s) == 0);
    for (const char *keys : {"nihcm", "nihcK"}) {
        type_keys(s, keys);
        CHECK(std::string(msime_select(s, position_of(s, "拟"))).empty());
        CHECK(std::string(msime_raw(s)) == "hc");
        CHECK(!has_code(s));
        msime_backspace(s);
        CHECK(std::string(msime_preedit(s)) == keys);
    }

    for (const char key : {';', '`', '/'}) {
        for (const char *keys : {"nihc", "nihcr", "nihcR", "nihcrK"}) {
            type_keys(s, keys);
            CHECK(msime_input_letter(s, key) == 0);
        }
    }
    msime_set_shuangpin(s, 3);
    type_keys(s, "nihk");
    CHECK(msime_input_letter(s, ';') == 0);
    type_keys(s, "n;");
    CHECK(syllable(s, 0) == "ning");
    msime_set_shuangpin(s, 0);

    turn_on(s, {"helpcode.shuangpin_helpcode_direct"}, 0);
    type_keys(s, "aaE");
    CHECK(!has_code(s));

    type_keys(s, "nihc;");
    CHECK(std::string(msime_raw(s)) == "nihc;");
    CHECK(top(s) == "你好");
    type_keys(s, "nihc;f");
    CHECK(before(s, "拟好", "你好"));
    CHECK(position_of(s, "你好") >= 0);
    CHECK(std::string(msime_preedit(s)) == "nihc;f");
    CHECK(std::string(msime_preedit_full(s)) == "ni'hao;f");
    CHECK(std::string(msime_preedit_split(s)) == "ni'hc;f");
    type_keys(s, "nihc;rk");
    CHECK(position_of(s, "你号") >= 0);
    CHECK(position_of(s, "你好") < 0);
    type_keys(s, "nihc;rkni");
    CHECK(!has_code(s));
    CHECK(msime_reading_count(s) == 3);
    CHECK(msime_input_letter(s, ';') == 1);
    CHECK(msime_input_letter(s, 'f') == 1);
    CHECK(has_code(s));
    CHECK(msime_reading_count(s) == 3);
    CHECK(before(s, "拟", "你"));
    for (const char *keys : {"nihc;", "nihc;r", "nihc;rk"}) {
        type_keys(s, keys);
        CHECK(msime_input_letter(s, ';') == 0);
    }

    type_keys(s, "aa");
    CHECK(msime_input_letter(s, '`') == 0);
    turn_on(s, {"helpcode.shuangpin_helpcode_trigger_backtick"});
    type_keys(s, "aa`k");
    CHECK(before(s, "啊", "阿"));
    CHECK(before(s, "呵", "阿"));
    type_keys(s, "n");
    CHECK(msime_input_letter(s, ';') == 0);
    CHECK(msime_input_letter(s, '`') == 0);
    CHECK(std::string(msime_raw(s)) == "n");
    msime_clear(s);
    CHECK(msime_input_letter(s, ';') == 0);
    CHECK(msime_input_letter(s, '`') == 0);

    type_keys(s, "aaEk");
    CHECK(!has_code(s));
    turn_on(s, {"helpcode.shuangpin_helpcode_trigger_uppercase"});
    type_keys(s, "aaEk");
    CHECK(all_candidates(s) == std::vector<std::string>{"阿"});
    type_keys(s, "nihcc");
    CHECK(!has_code(s));
    CHECK(msime_reading_count(s) == 3);
    type_keys(s, "nihcRkN");
    CHECK(!has_code(s));
    CHECK(msime_reading_count(s) == 3);

    type_keys(s, "aayiEk");
    CHECK(std::string(msime_select(s, position_of(s, "阿"))).empty());
    CHECK(std::string(msime_picked_text(s)) == "阿");
    CHECK(std::string(msime_raw(s)) == "yi");
    type_keys(s, "aayiE");
    CHECK(std::string(msime_select(s, position_of(s, "阿"))).empty());
    CHECK(std::string(msime_picked_text(s)) == "阿");
    CHECK(std::string(msime_raw(s)) == "yi");

    msime_set_shuangpin(s, 3);
    type_keys(s, "n;");
    CHECK(syllable(s, 0) == "ning");
    type_keys(s, "nihk;f");
    CHECK(before(s, "拟好", "你好"));
    CHECK(msime_input_letter(s, ';') == 0);

    msime_set_shuangpin(s, 0);
    turn_on(s, {"helpcode.shuangpin_helpcode_direct"});
    type_keys(s, "aa");
    CHECK(std::string(msime_candidate_annotation(s, position_of(s, "阿"))) == "(eK)");
    turn_on(s, {"helpcode.show_sp_helpcode_in_candidate_window"}, 0);
    type_keys(s, "aa");
    CHECK(std::string(msime_candidate_annotation(s, position_of(s, "阿"))) == "a");

    type_keys(s, "aaeK");
    CHECK(std::string(msime_commit_raw(s)) == "aaeK");
    return report();
}
