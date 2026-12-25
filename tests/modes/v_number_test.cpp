#include "support.h"

#include "msime/modes/v_mode.h"

static std::string reading(const std::string &input) {
    for (const auto &item : msime::query_v_mode(input)) {
        if (item.annotation == "中文数字") return item.text;
    }
    return "";
}

int main(int argc, char **argv) {
    CHECK(reading("10") == "十");
    CHECK(reading("15") == "十五");
    CHECK(reading("110") == "一百一十");
    CHECK(reading("10001") == "一万零一");
    CHECK(reading("100000001") == "一亿零一");
    CHECK(reading("123456789") == "一亿二千三百四十五万六千七百八十九");
    CHECK(reading("1234567890") == "十二亿三千四百五十六万七千八百九十");
    CHECK(reading("1000000000") == "十亿");
    CHECK(reading("1000000010000") == "一万亿零一万");
    CHECK(reading("1234567890123") == "一万二千三百四十五亿六千七百八十九万零一百二十三");
    CHECK(reading("999999999999999") == "九百九十九万九千九百九十九亿九千九百九十九万九千九百九十九");
    CHECK(reading("99999*99999") == "九十九亿九千九百八十万零一");
    CHECK(reading("0-10") == "负十");
    CHECK(msime::financial_number(10) == "壹拾");
    CHECK(msime::financial_number(100000001) == "壹亿零壹");
    CHECK(msime::financial_number(1234567890) == "壹拾贰亿叁仟肆佰伍拾陆万柒仟捌佰玖拾");
    CHECK(msime::query_v_mode("1000000000000000").empty());
    CHECK(msime::query_v_mode("9999999999999999").empty());
    CHECK(msime::query_v_mode("999999999*9999999").size() == 1);
    {
        Fixture fixture(argc, argv, "v_number");
        MsimeSession *s = fixture.s;
        msime_set_raw(s, "v1234567890");
        CHECK(has_candidate(s, "十二亿三千四百五十六万七千八百九十"));
        msime_set_raw(s, "v99999*99999");
        CHECK(has_candidate(s, "9999800001"));
    }
    return report();
}
