#include "mode_support.h"

namespace {

void entry(MsimeSession *s) {
    msime_set_scheme(s, 0);
    enter_keys(s, "v1");
    CHECK(by_mode(s));
    enter_keys(s, "V1");
    CHECK(by_mode(s));
    enter_keys(s, "V(");
    CHECK(by_mode(s));
    enter_keys(s, "vip");
    CHECK(!by_mode(s));
    CHECK(std::string(msime_raw(s)) == "vip");
    enter_keys(s, "Vi");
    CHECK(!by_mode(s));
    enter_keys(s, "V");
    CHECK(msime_candidate_count(s) == 0);
    CHECK(std::string(msime_space(s)) == "V");
    enter_keys(s, "v");
    CHECK(!by_mode(s));
    msime_clear(s);
    CHECK(msime_input_letter(s, 'V') == 1);
    CHECK(msime_input_letter(s, '.') == 0);
    CHECK(msime_input_digit(s, '7') == 1);
    CHECK(by_mode(s));

    msime_set_scheme(s, 1);
    enter_keys(s, "v1");
    CHECK(!by_mode(s));
    CHECK(std::string(msime_raw(s)) == "v");
    enter_keys(s, "V1");
    CHECK(by_mode(s));

    msime_set_scheme(s, 3);
    enter_keys(s, "v1");
    CHECK(!by_mode(s));
    enter_keys(s, "V12");
    CHECK(by_mode(s));

    msime_set_scheme(s, 4);
    enter_keys(s, "V1");
    CHECK(!by_mode(s));
    msime_set_scheme(s, 0);
}

void numbers(MsimeSession *s) {
    CHECK_LIST(s, "V123", "壹佰贰拾叁", "一百二十三", "壹佰贰拾叁元整", "CXXIII");
    CHECK_LIST(s, "V12345", "壹万贰仟叁佰肆拾伍", "一万二千三百四十五", "壹万贰仟叁佰肆拾伍元整", "12,345");
    CHECK_LIST(s, "V1234", "壹仟贰佰叁拾肆", "一千二百三十四", "壹仟贰佰叁拾肆元整", "MCCXXXIV", "1,234");
    CHECK_LIST(s, "V123.45", "壹佰贰拾叁点肆伍", "一百二十三点四五", "壹佰贰拾叁元肆角伍分");
    CHECK_LIST(s, "V10", "壹拾", "十", "壹拾元整", "X");
    CHECK_LIST(s, "V0", "零", "零元整");
    CHECK_LIST(s, "V007", "柒", "七", "柒元整", "VII");
    CHECK_LIST(s, "V3999", "叁仟玖佰玖拾玖", "三千九百九十九", "叁仟玖佰玖拾玖元整", "MMMCMXCIX", "3,999");
    CHECK_LIST(s, "V4000", "肆仟", "四千", "肆仟元整", "4,000");
    CHECK_LIST(s, "V100000001", "壹亿零壹", "一亿零一", "壹亿零壹元整", "100,000,001");
    CHECK_LIST(s, "V100.05", "壹佰点零伍", "一百点零五", "壹佰元零伍分");
    CHECK_LIST(s, "V0.45", "零点肆伍", "零点四五", "肆角伍分");
    CHECK_LIST(s, "V1.005", "壹点零零伍", "一点零零五", "壹元零壹分");
    CHECK_LIST(s, "V9.999", "玖点玖玖玖", "九点九九九", "壹拾元整");
    CHECK_LIST(s, "V0.5", "零点伍", "零点五", "伍角");
    CHECK_LIST(s, "V0.00", "零点零零", "零元整");
    CHECK_LIST(s, "V1000000000000000");
    CHECK_LIST(s, "V1000000000000000.5");
}

void expressions(MsimeSession *s) {
    CHECK_LIST(s, "V1+2*3", "7", "1+2*3=7", "柒", "七", "柒元整");
    CHECK_PREFIX(s, "V10/4", "2.5", "10/4=2.5", "贰点伍", "二点五", "贰元伍角");
    CHECK_PREFIX(s, "V0.1+0.2", "0.3");
    CHECK_PREFIX(s, "V1/3", "0.333333333333");
    CHECK_PREFIX(s, "V100.1-100", "0.1");
    CHECK_PREFIX(s, "V200.35-200", "0.35");
    CHECK_PREFIX(s, "V1000.01-1000", "0.01");
    CHECK_PREFIX(s, "V0.3-0.1-0.2", "0");
    CHECK_PREFIX(s, "V1234567890.12+0.01", "1234567890.13");
    CHECK_PREFIX(s, "V123456789012+1", "123456789013");
    CHECK_PREFIX(s, "V2^0.5*2^0.5-2", "0");
    CHECK_PREFIX(s, "V7%3", "1");
    CHECK_PREFIX(s, "V2*6%4", "0");
    CHECK_PREFIX(s, "V2+3*4^2", "50");
    CHECK_PREFIX(s, "V2^(3^2)", "512");
    CHECK_PREFIX(s, "V(2^3)^2", "64");
    CHECK_PREFIX(s, "V(-2)*3", "-6", "(-2)*3=-6", "负陆", "负六");
    CHECK(msime_candidate_count(s) == 4);
    CHECK_PREFIX(s, "V2^-2", "0.25");
    CHECK_PREFIX(s, "V10^20", "1e20", "10^20=1e20");
    CHECK(msime_candidate_count(s) == 2);
    CHECK_PREFIX(s, "V10^15", "1000000000000000", "10^15=1000000000000000");
    CHECK(msime_candidate_count(s) == 2);
    CHECK_PREFIX(s, "V999999999999999+0", "999999999999999");
    CHECK(msime_candidate_count(s) == 5);
    CHECK_PREFIX(s, "V1/10^7", "1e-7");
    CHECK(msime_candidate_count(s) == 2);
    CHECK_PREFIX(s, "V1/10^6", "0.000001");
    CHECK_PREFIX(s, "V1-1", "0", "1-1=0", "零", "零元整");
    for (const char *bad : {"V1/0", "V1%0", "V1+", "V(1+2", "V1..2", "V1.", "V2(3)", "V2**10", "V2^3^2", "V3*-2^2",
                            "V2^-3^2", "V2026.10.1", "V(-2^2)", "V1+.5", "V10^400"}) {
        CHECK_LIST(s, bad);
        CHECK(by_mode(s));
    }
}

void selection(MsimeSession *s) {
    enter_keys(s, "V123");
    CHECK(msime_input_letter(s, 'b') == 1);
    CHECK(std::string(msime_key_commit(s)) == "一百二十三");
    CHECK(msime_composing(s) == 0);
    enter_keys(s, "V123");
    CHECK(msime_input_letter(s, 'A') == 1);
    CHECK(std::string(msime_key_commit(s)) == "壹佰贰拾叁");
    enter_keys(s, "V123");
    CHECK(msime_input_letter(s, 'z') == 1);
    CHECK(std::string(msime_key_commit(s)).empty());
    CHECK(std::string(msime_raw(s)) == "v123");
    enter_keys(s, "V10/3");
    CHECK(msime_input_letter(s, '$') == 1);
    CHECK(std::string(msime_key_commit(s)) == "叁元叁角叁分");
    enter_keys(s, "V1-9");
    CHECK(msime_input_letter(s, '$') == 1);
    CHECK(std::string(msime_key_commit(s)).empty());
    CHECK(msime_composing(s) == 1);
    enter_keys(s, "V1+2*3");
    CHECK(std::string(msime_enter(s)) == "7");
    enter_keys(s, "V1+2*3");
    CHECK(std::string(msime_space(s)) == "7");
    enter_keys(s, "V1+");
    CHECK(std::string(msime_enter(s)) == "V1+");
    enter_keys(s, "V12");
    CHECK(std::string(msime_preedit(s)) == "V12");
    CHECK(msime_backspace(s) == 1);
    CHECK(msime_backspace(s) == 1);
    CHECK(std::string(msime_preedit(s)) == "V");
    CHECK(msime_backspace(s) == 1);
    CHECK(msime_composing(s) == 0);
}

void options(MsimeSession *s) {
    CHECK(msime_set_option_by_key(s, "utility.v_mode", 0) == 1);
    enter_keys(s, "v1");
    CHECK(!by_mode(s));
    CHECK(std::string(msime_raw(s)) == "v");
    enter_keys(s, "V1");
    CHECK(!by_mode(s));
    msime_set_option_by_key(s, "utility.v_mode", 1);
    enter_keys(s, "V12");
    msime_set_option_by_key(s, "utility.v_mode", 0);
    CHECK(msime_composing(s) == 0);
    msime_set_option_by_key(s, "utility.v_mode", 1);
    enter_keys(s, "ni");
    msime_set_option_by_key(s, "utility.v_mode", 0);
    CHECK(msime_composing(s) == 1);
    msime_set_option_by_key(s, "utility.v_mode", 1);
}

} // namespace

int main(int argc, char **argv) {
    Fixture fixture(argc, argv, "v_mode");
    MsimeSession *s = fixture.s;
    entry(s);
    numbers(s);
    expressions(s);
    selection(s);
    options(s);
    return report();
}
