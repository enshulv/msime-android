#include "helpcode_support.h"

int main(int argc, char **argv) {
    Fixture fixture(argc, argv, "helpcode_quanpin");
    MsimeSession *s = fixture.s;
    const std::string table = write_table("helpcode_quanpin", kFixtureCodes);
    CHECK(msime_set_helpcode(s, table.c_str()) == 1);

    type_keys(s, "aE");
    CHECK(top(s) != "阿");
    turn_on(s, {"helpcode.quanpin_helpcode"});

    type_keys(s, "aE");
    CHECK(top(s) == "阿");
    CHECK(position_of(s, "啊") > 0);
    CHECK(std::string(msime_preedit(s)) == "a E");

    type_keys(s, "aK");
    CHECK(before(s, "啊", "阿"));
    CHECK(before(s, "呵", "阿"));
    CHECK(before(s, "阿", "锕"));

    type_keys(s, "aA");
    CHECK(before(s, "啊", "阿"));
    CHECK(before(s, "锕", "阿"));

    type_keys(s, "aEK");
    CHECK(all_candidates(s) == std::vector<std::string>{"阿"});
    type_keys(s, "aKA");
    CHECK(top(s) == "啊");
    CHECK(position_of(s, "阿") < 0);

    type_keys(s, "aZZ");
    CHECK(position_of(s, "啊") < 0);
    CHECK(position_of(s, "阿") < 0);
    CHECK(std::string(msime_space(s)) == "aZZ");
    type_keys(s, "aZZ");
    CHECK(std::string(msime_commit_raw(s)) == "aZZ");

    type_keys(s, "ae");
    CHECK(msime_reading_count(s) == 2);
    CHECK(!has_code(s));

    type_keys(s, "ayiE");
    CHECK(before(s, "阿姨", "安逸"));
    CHECK(position_of(s, "阿") >= 0);
    CHECK(msime_reading_count(s) == 2);
    CHECK(has_code(s));
    CHECK(std::string(msime_preedit(s)) == "a yi E");
    type_keys(s, "ayiR");
    CHECK(before(s, "阿依", "阿姨"));
    CHECK(before(s, "阿以", "阿姨"));
    type_keys(s, "ayiN");
    CHECK(top(s) == "阿姨");
    type_keys(s, "ayiEN");
    CHECK(position_of(s, "阿姨") == 0);
    CHECK(position_of(s, "阿依") < 0);
    type_keys(s, "ayiEK");
    CHECK(all_candidates(s) == std::vector<std::string>{"阿"});
    CHECK(std::string(msime_select(s, 0)).empty());
    CHECK(std::string(msime_picked_text(s)) == "阿");
    CHECK(std::string(msime_raw(s)) == "yi");
    CHECK(!has_code(s));

    type_keys(s, "ayimenER");
    CHECK(position_of(s, "阿姨们") >= 0);
    CHECK(position_of(s, "阿依") >= 0);
    CHECK(position_of(s, "阿姨") < 0);
    type_keys(s, "ayimenEN");
    CHECK(position_of(s, "阿姨") >= 0);
    CHECK(position_of(s, "阿姨们") < 0);

    type_keys(s, "nihaoF");
    CHECK(before(s, "拟好", "你好"));
    type_keys(s, "nihaoRK");
    CHECK(position_of(s, "你号") >= 0);
    CHECK(position_of(s, "你好") < 0);

    type_keys(s, "ayiE");
    CHECK(std::string(msime_commit_raw(s)) == "ayiE");

    type_keys(s, "nhE");
    CHECK(!has_code(s));

    type_keys(s, "E");
    CHECK(!has_code(s));

    type_keys(s, "Ni");
    CHECK(std::string(msime_candidate_text(s, 0)) == "Ni");
    type_keys(s, "NiF");
    CHECK(std::string(msime_candidate_text(s, 0)) == "NiF");

    type_keys(s, "aEK");
    msime_backspace(s);
    CHECK(top(s) == "阿");
    CHECK(msime_candidate_count(s) > 1);

    CHECK(msime_set_helpcode(s, "") == 0);
    type_keys(s, "aEK");
    CHECK(!has_code(s));
    CHECK(msime_set_helpcode(s, "no_such_file.txt") == 0);
    type_keys(s, "nihao");
    CHECK(top(s) == "你好");

    CHECK(msime_set_helpcode(s, table.c_str()) == 1);
    type_keys(s, "aE");
    CHECK(std::string(msime_candidate_annotation(s, 0)) == "a");
    turn_on(s, {"helpcode.show_qp_helpcode_in_candidate_window"});
    type_keys(s, "a");
    CHECK(position_of(s, "阿") >= 0);
    CHECK(std::string(msime_candidate_annotation(s, position_of(s, "阿"))) == "(EK)");
    type_keys(s, "ayi");
    CHECK(std::string(msime_candidate_annotation(s, position_of(s, "阿姨"))) == "(EN)");
    type_keys(s, "ayimen");
    CHECK(std::string(msime_candidate_annotation(s, position_of(s, "阿姨们"))) == "(ER)");
    const std::string many = write_table("helpcode_quanpin_many", "阿=ek\n啊=ka\n锕=ja|ek\n呵=kk|av\n姨=ny\n");
    CHECK(msime_set_helpcode(s, many.c_str()) == 1);
    type_keys(s, "aEK");
    CHECK((all_candidates(s) == std::vector<std::string>{"阿", "锕"}));
    type_keys(s, "aJA");
    CHECK((all_candidates(s) == std::vector<std::string>{"锕"}));
    CHECK(std::string(msime_candidate_annotation(s, 0)) == "(JA)");
    type_keys(s, "aEA");
    CHECK(all_candidates(s).empty() || top(s) == "aEA");
    type_keys(s, "aA");
    CHECK(before(s, "呵", "阿"));
    CHECK(before(s, "啊", "阿"));

    return report();
}
