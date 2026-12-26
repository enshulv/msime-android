#include "mode_support.h"

#include <cstring>

namespace {

int fake_lunar(void *, int year, int month, int day, char *out, int capacity) {
    const std::string text = "农历" + std::to_string(year) + "." + std::to_string(month) + "." + std::to_string(day);
    if (static_cast<int>(text.size()) >= capacity) return 0;
    std::memcpy(out, text.c_str(), text.size() + 1);
    return 1;
}

void keywords(MsimeSession *s) {
    CHECK_LIST(s, "Trq", "2026年12月24日", "2026-12-24", "2026/12/24", "2026.12.24", "20261224", "26年12月24日",
               "12月24日", "12-24", "1224", "2026年12月24日 星期四", "12月24日 周四", "2026-12-24 Thu",
               "2026-12-24 14:05", "12月24日 14:05", "二〇二六年十二月二十四日", "贰零贰陆年壹贰月贰肆日",
               "农历2026.12.24", "2026年第52周 星期四");
    const std::vector<std::string> time{"14:05",
                                        "14:05:09",
                                        "1405",
                                        "140509",
                                        "下午2:05",
                                        "下午2点05分",
                                        "下午两点五分",
                                        "2:05 PM",
                                        "2:05pm",
                                        "02:05:09 PM",
                                        "2026-12-24 14:05:09",
                                        "2026年12月24日 14:05",
                                        "12月24日 下午2:05"};
    for (const char *keyword : {"Tsj", "Tshijian", "Ttime"}) {
        enter_keys(s, keyword);
        CHECK(texts(s) == time);
    }
    for (const char *keyword : {"Txq", "Txingqi", "Tweek", "Tday"}) {
        CHECK_LIST(s, keyword, "星期四", "Thursday", "Thu");
    }
    for (const char *keyword : {"Trqsj", "Tsjrq", "Triqishijian", "Tshijianriqi", "Tdatetime"}) {
        CHECK_LIST(s, keyword, "2026年12月24日14:05:09", "2026-12-24 14:05:09", "2026年12月24日14:05",
                   "2026-12-24 14:05", "2026/12/24 14:05:09", "2026年12月24日下午2:05", "2026-12-24T14:05:09");
    }
    for (const char *keyword : {"Triqi", "Tdate"}) {
        CHECK_PREFIX(s, keyword, "2026年12月24日");
    }
    CHECK_LIST(s, "Ttoday");
    CHECK(by_mode(s));
    CHECK_LIST(s, "Tr");
    CHECK(std::string(msime_space(s)) == "Tr");
}

void spoken(MsimeSession *s) {
    msime_set_fixed_time(s, 2026, 12, 27, 2, 30, 0, 0);
    enter_keys(s, "Tsj");
    CHECK(has_candidate(s, "上午两点半"));
    CHECK_LIST(s, "Txq", "星期日", "星期天", "Sunday", "Sun");
    msime_set_fixed_time(s, 2027, 1, 1, 0, 0, 0, 5);
    enter_keys(s, "Tsj");
    CHECK(has_candidate(s, "上午十二点"));
    enter_keys(s, "Trq");
    CHECK(has_candidate(s, "2026年第53周 星期五"));
    msime_set_fixed_time(s, 2026, 12, 24, 14, 5, 9, 4);
}

void specified(MsimeSession *s) {
    for (const char *keys : {"T20241225", "T2024/12/25"}) {
        CHECK_PREFIX(s, keys, "2024年12月25日", "2024-12-25");
        CHECK(msime_candidate_count(s) == 16);
        CHECK(has_candidate(s, "2024年12月25日 星期三"));
        CHECK(has_candidate(s, "农历2024.12.25"));
        CHECK(!has_candidate(s, "2024-12-25 14:05"));
    }
    CHECK_PREFIX(s, "T12/25", "2026年12月25日");
    CHECK_PREFIX(s, "T//25", "2026年12月25日");
    CHECK_LIST(s, "T/12", "2026年12月", "2026-12", "2026/12", "2026.12", "二〇二六年十二月");
    CHECK_LIST(s, "T2024/12", "2024年12月", "2024-12", "2024/12", "2024.12", "二〇二四年十二月");
    CHECK_LIST(s, "T:30", "00:30", "0030", "上午12:30", "上午12点30分", "上午十二点半", "12:30 AM", "12:30am");
    CHECK_LIST(s, "T9:05", "09:05", "0905", "上午9:05", "上午9点05分", "上午九点五分", "9:05 AM", "9:05am");
    CHECK_LIST(s, "T14:30:00", "14:30:00", "143000", "02:30:00 PM");
    CHECK_LIST(s, "T2024122514:30", "2024-12-25 14:30:00", "2024年12月25日 14:30", "12月25日 下午2:30");
    CHECK_LIST(s, "T2024122514::05", "2024-12-25 14:00:05");
    CHECK_LIST(s, "T2024122514:30:05", "2024-12-25 14:30:05");
    for (const char *bad :
         {"T20230229", "T24:00", "T1225", "T2024/", "T/25", "T13/1", "T12:60", "T20241301", "T202412251"}) {
        CHECK_LIST(s, bad);
        CHECK(by_mode(s));
    }
    CHECK_PREFIX(s, "T20240229", "2024年2月29日", "2024-02-29");
}

void admission(MsimeSession *s) {
    msime_clear(s);
    msime_input_letter(s, 'T');
    type_keys(s, "123");
    CHECK(msime_input_letter(s, '/') == 0);
    CHECK(msime_input_letter(s, ':') == 0);
    CHECK(msime_input_letter(s, 'a') == 0);
    CHECK(std::string(msime_preedit(s)) == "T123");

    enter_keys(s, "Trq");
    CHECK(msime_input_digit(s, '2') == 1);
    CHECK(std::string(msime_key_commit(s)) == "2026-12-24");
    CHECK(msime_composing(s) == 0);

    enter_keys(s, "T20241225");
    CHECK(msime_input_digit(s, '1') == 1);
    CHECK(std::string(msime_raw(s)) == "t202412251");
    enter_keys(s, "T12/25");
    CHECK(msime_input_digit(s, '1') == 1);
    CHECK(std::string(msime_key_commit(s)) == "2026年12月25日");

    enter_keys(s, "T2024122514:30:05");
    CHECK(msime_input_letter(s, ':') == 0);
    CHECK(std::string(msime_enter(s)) == "T2024122514:30:05");

    CHECK(msime_set_option_by_key(s, "utility.date_time_mode", 0) == 1);
    msime_clear(s);
    msime_input_letter(s, 'T');
    CHECK(msime_input_letter(s, '/') == 0);
    CHECK(!by_mode(s));
    msime_set_option_by_key(s, "utility.date_time_mode", 1);
}

void schemes(MsimeSession *s) {
    msime_set_scheme(s, 1);
    CHECK_PREFIX(s, "Tuijm", "14:05");
    CHECK_PREFIX(s, "Txkqi", "星期四");
    CHECK_PREFIX(s, "Trq", "2026年12月24日");
    msime_set_scheme(s, 3);
    CHECK_PREFIX(s, "Trq", "2026年12月24日");
    CHECK_PREFIX(s, "Tdatetime", "2026年12月24日14:05:09");
    msime_set_scheme(s, 0);
}

void mixed(MsimeSession *s) {
    enter_keys(s, "riqi");
    const std::vector<std::string> list = texts(s);
    std::vector<std::string> dates;
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (std::string(msime_candidate_source(s, i)) == "datetime") dates.push_back(msime_candidate_text(s, i));
    }
    CHECK((dates == std::vector<std::string>{"2026年12月24日", "2026-12-24", "2026/12/24"}));
}

} // namespace

int main(int argc, char **argv) {
    Fixture fixture(argc, argv, "date_time");
    MsimeSession *s = fixture.s;
    msime_set_fixed_time(s, 2026, 12, 24, 14, 5, 9, 4);
    CHECK(msime_set_option_by_key(s, "frequency_adjustment.mode", 0) == 1);
    msime_set_lunar_calendar(s, fake_lunar, nullptr);
    keywords(s);
    spoken(s);
    specified(s);
    admission(s);
    schemes(s);
    mixed(s);
    msime_set_lunar_calendar(s, nullptr, nullptr);
    enter_keys(s, "Trq");
    CHECK(msime_candidate_count(s) == 17);
    return report();
}
