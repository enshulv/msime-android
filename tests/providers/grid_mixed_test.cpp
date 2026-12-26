#include "grid_fixture.h"
#include "msime/capi/dictionary.h"

using grid_fixture::list;
using grid_fixture::typed;

int main() {
    {
        grid_fixture::Words words;
        words.pinyin = {{"ri'qi", "日期", 1000},
                        {"ri'qi", "日气", 10},
                        {"kai'xin", "开心", 1000},
                        {"ni", "你", 100},
                        {"shi'jian'ri'qi", "时间日期", 1000},
                        {"e'wai", "额外", 100}};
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
        CHECK(msime_set_option_by_key(s, "utility.mixed_candidates", 1) == 1);

        msime_add_quick_phrase(s, "dz1", "一号地址");
        CHECK_TEXT(typed(s, "39"), "额外 | 一号地址");

        for (int i = 10; i < 32; ++i) {
            const std::string number = std::to_string(i);
            msime_add_quick_phrase(s, ("dz" + number).c_str(), ("长码地址" + number).c_str());
        }
        msime_add_quick_phrase(s, "dz", "整串地址");
        const std::string crowded = typed(s, "39");
        CHECK(crowded.rfind("整串地址 | 额外", 0) == 0);
        size_t phrases = 0;
        for (int i = 0; i < msime_candidate_count(s); ++i)
            phrases += std::string(msime_candidate_source(s, i)) == "phrase";
        CHECK(phrases == 20);

        CHECK(msime_phrase_save(s, nullptr, nullptr, "dz", "常用地址", 1000) == 0);
        CHECK(typed(s, "39").rfind("常用地址 | 整串地址 | 额外", 0) == 0);
    }
    return report();
}
