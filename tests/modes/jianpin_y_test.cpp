#include "mode_support.h"

int main(int argc, char **argv) {
    Fixture fixture(argc, argv, "jianpin_y");
    MsimeSession *s = fixture.s;

    enter_keys(s, "Jnu");
    CHECK(!by_mode(s));

    msime_set_scheme(s, 1);
    enter_keys(s, "Jnu");
    CHECK(by_mode(s));
    CHECK(has_candidate(s, "你说"));
    CHECK(msime_candidate_count(s) <= 100);
    CHECK(std::string(msime_candidate_source(s, 0)) == "superjianpin");
    enter_keys(s, "JNU");
    CHECK(has_candidate(s, "你说"));
    enter_keys(s, "Jns");
    CHECK(!has_candidate(s, "你说"));
    enter_keys(s, "Jvg");
    CHECK(has_candidate(s, "中国"));
    enter_keys(s, "Jzg");
    CHECK(!has_candidate(s, "中国"));
    enter_keys(s, "Jn");
    CHECK(msime_candidate_count(s) == 24);
    msime_set_option_by_key(s, "utility.jianpin_mode", 0);
    enter_keys(s, "Jnu");
    CHECK(!by_mode(s));
    msime_set_option_by_key(s, "utility.jianpin_mode", 1);
    msime_set_scheme(s, 0);

    CHECK_PREFIX(s, "Yhel", "hel");
    CHECK(std::string(msime_candidate_source(s, 0)) == "raw");
    CHECK(has_candidate(s, "help"));
    CHECK(has_candidate(s, "hello"));
    enter_keys(s, "Yhello");
    CHECK(msime_candidate_count(s) >= 2);
    CHECK(std::string(msime_candidate_text(s, 0)) == "hello");
    for (int i = 1; i < msime_candidate_count(s); ++i) CHECK(std::string(msime_candidate_text(s, i)) != "hello");
    CHECK_LIST(s, "Yzzzq", "zzzq");
    CHECK(std::string(msime_space(s)) == "zzzq ");
    CHECK_PREFIX(s, "YHel", "Hel");
    CHECK(has_candidate(s, "Help"));
    CHECK(!has_candidate(s, "help"));
    CHECK_PREFIX(s, "YHEL", "HEL");
    CHECK(has_candidate(s, "HELP"));
    enter_keys(s, "Yhel");
    CHECK(std::string(msime_space(s)) == "hel ");
    enter_keys(s, "Yhel");
    CHECK(std::string(msime_select(s, 1)).back() == ' ');
    msime_set_option_by_key(s, "input.english_commit_with_space", 0);
    enter_keys(s, "Yhel");
    CHECK(std::string(msime_space(s)) == "hel");
    msime_set_option_by_key(s, "input.english_commit_with_space", 1);
    CHECK_PREFIX(s, "YHeL", "HeL");
    enter_keys(s, "Yhel");
    const std::string second = msime_candidate_text(s, 1);
    CHECK(msime_input_digit(s, '2') == 1);
    CHECK(second + " " == msime_key_commit(s));
    CHECK(msime_user_word_count(s) == 0);
    return report();
}
