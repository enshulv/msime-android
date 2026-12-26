#include "grid_fixture.h"

using grid_fixture::list;
using grid_fixture::typed;

int main() {
    {
        grid_fixture::Words words;
        words.pinyin = {{"ri'qi", "日期", 1000},
                        {"ri'qi", "日气", 10},
                        {"kai'xin", "开心", 1000},
                        {"ni", "你", 100},
                        {"shi'jian'ri'qi", "时间日期", 1000}};
        grid_fixture::Session session("grid_mixed", words);
        MsimeSession *s = session.s;
        msime_set_fixed_time(s, 2026, 3, 7, 9, 5, 4, 6);
        msime_set_option_by_key(s, "general.emoji_mixed_input", 1);
        msime_set_option_by_key(s, "general.kaomoji_mixed_input", 1);

        CHECK(typed(s, "7474").rfind("日期 | 2026", 0) == 0);
        CHECK_TEXT(std::string(msime_candidate_source(s, 1)), "datetime");
        CHECK(msime_candidate_consumed(s, 1) == 4);

        const std::string time_and_date = msime::grid_encode(msime::KeyGrid::NineKey, "shijianriqi");
        CHECK(typed(s, time_and_date).rfind("时间日期 | 2026", 0) == 0);

        msime_add_quick_phrase(s, "nh", "很高兴认识你");
        CHECK(typed(s, "64").find("很高兴认识你") != std::string::npos);
        CHECK(typed(s, "642").find("很高兴认识你") == std::string::npos);

        const std::string mixed = typed(s, "524946");
        CHECK(mixed.rfind("开心", 0) == 0);
        CHECK(mixed.find("(＾▽＾)") != std::string::npos);

        CHECK(msime_set_option_by_key(s, "utility.mixed_candidates", 0) == 1);
        CHECK_TEXT(typed(s, "524946"), "开心");
        CHECK(typed(s, "64").find("很高兴认识你") == std::string::npos);
        CHECK_TEXT(typed(s, "7474"), "日期 | 日气");
    }
    return report();
}
