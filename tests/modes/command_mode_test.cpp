#include "mode_support.h"
#include "msime/capi/pack_commands.h"

#include <algorithm>

namespace {

size_t found_at(const std::vector<std::string> &list, const std::string &text) {
    return static_cast<size_t>(std::find(list.begin(), list.end(), text) - list.begin());
}

int fake_lunar(void *, int, int, int, char *out, int capacity) {
    std::snprintf(out, static_cast<size_t>(capacity), "丙午年正月初九");
    return 1;
}

std::vector<std::string> listed(MsimeSession *s, const std::string &code) {
    msime_clear(s);
    if (msime_enter_mode(s, '/') != 1) return {};
    type_keys(s, code);
    return texts(s);
}

} // namespace

int main(int argc, char **argv) {
    Fixture fixture(argc, argv, "command_mode");
    MsimeSession *s = fixture.s;
    msime_set_fixed_time(s, 2026, 12, 27, 14, 5, 0, 0);
    msime_set_lunar_calendar(s, fake_lunar, nullptr);

    CHECK(msime_enter_mode(s, '/') == 0);
    CHECK(std::string(msime_available_modes(s)).find('/') == std::string::npos);

    CHECK(msime_set_option_by_key(s, "utility.command", 1) == 1);
    CHECK(std::string(msime_available_modes(s)).find('/') != std::string::npos);

    CHECK(listed(s, "") == (std::vector<std::string>{"/", "2026年12月27日", "14:05", "星期日", "丙午年一月初九",
                                                     "2026年第4季度", "已过360天/剩5天", "已过51周/剩2周", "马年"}));
    CHECK(std::string(msime_space(s)) == "/");
    listed(s, "");
    CHECK(std::string(msime_enter(s)) == "/");

    const std::vector<std::string> dates = listed(s, "rq");
    CHECK(dates.size() == 20);
    CHECK(dates.front() == "2026年12月27日");
    CHECK(dates[14] == "二〇二六年十二月二十七日");
    CHECK(dates[16] == "丙午年一月初九");
    CHECK(dates.back() == "今天(12月27日 星期日)");
    CHECK(listed(s, "date") == dates);
    CHECK(listed(s, "sj").size() == 13);
    CHECK(listed(s, "xq") == (std::vector<std::string>{"星期日", "星期天", "Sunday", "Sun"}));
    CHECK(listed(s, "nl") ==
          (std::vector<std::string>{"丙午年一月初九", "丙午年一月初九 星期日", "丙午年一月初九 周日"}));
    CHECK(listed(s, "daojishi") == (std::vector<std::string>{"已过360天/剩5天"}));
    CHECK(listed(s, "shu") == (std::vector<std::string>{"马年"}));
    CHECK(listed(s, "s") == (std::vector<std::string>{"14:05", "马年"}));
    CHECK(listed(s, "xyz").empty());
    CHECK(std::string(msime_space(s)) == "/xyz");

    listed(s, "");
    CHECK(msime_input_digit(s, '2') == 1);
    CHECK(std::string(msime_key_commit(s)) == "/2");
    CHECK(msime_composing(s) == 0);
    listed(s, "");
    CHECK(msime_input_letter(s, '0') == 1);
    CHECK(std::string(msime_key_commit(s)) == "/0");
    listed(s, "rq");
    CHECK(msime_input_digit(s, '2') == 1);
    CHECK(std::string(msime_key_commit(s)) == "2026-12-27");

    listed(s, "");
    CHECK(msime_input_letter(s, 'A') == 1);
    CHECK(std::string(msime_key_commit(s)) == "/");
    CHECK(std::string(msime_raw(s)) == "a");
    listed(s, "rq");
    CHECK(msime_input_letter_as_typed(s, 'A') == 1);
    CHECK(std::string(msime_key_commit(s)) == "/rq");
    CHECK(msime_composing(s) == 1);
    CHECK(std::string(msime_raw(s)) == "a");

    msime_set_fixed_time(s, 2027, 2, 1, 9, 0, 0, 1);
    CHECK(listed(s, "zhou") == (std::vector<std::string>{"已过4周/剩48周"}));
    msime_set_fixed_time(s, 2027, 1, 1, 9, 0, 0, 5);
    CHECK(listed(s, "zhou") == (std::vector<std::string>{"已过52周/剩1周"}));
    msime_set_fixed_time(s, 2026, 12, 27, 14, 5, 0, 0);

    msime_set_pack_commands(s, "sign\t签名\t示例名\nrq\t我的日期\t今日\nsj\t别名\t14:05\nsign\t后来的\t被忽略\n"
                               "broken\nempty\t空\t\n");
    CHECK(listed(s, "sign") == (std::vector<std::string>{"示例名"}));
    const std::vector<std::string> own = listed(s, "rq");
    CHECK(own.size() == 20);
    CHECK(own[0] == "今日");
    CHECK(own[1] == "2026年12月27日");
    CHECK(std::string(msime_candidate_annotation(s, 1)) == "我的日期");
    CHECK(listed(s, "s") == (std::vector<std::string>{"示例名", "14:05", "马年"}));
    CHECK(std::string(msime_candidate_annotation(s, 0)) == "签名");
    CHECK(found_at(listed(s, ""), "示例名") == 1);
    CHECK(listed(s, "empty").empty());

    std::string many;
    for (int i = 0; i < 300; ++i) {
        std::string trigger = "q";
        for (int value = i, digit = 0; digit < 3; ++digit, value /= 26) trigger += static_cast<char>('a' + value % 26);
        many += trigger + "\t题\t第" + std::to_string(i) + "条\n";
    }
    msime_set_pack_commands(s, many.c_str());
    CHECK(listed(s, "q").size() == 18);
    CHECK(listed(s, "qvjaa").empty());
    CHECK(listed(s, "qvja").size() == 1);
    CHECK(listed(s, "qwja").empty());

    CHECK(msime_set_option_by_key(s, "utility.command", 0) == 1);
    CHECK(msime_enter_mode(s, '/') == 0);

    return report();
}
