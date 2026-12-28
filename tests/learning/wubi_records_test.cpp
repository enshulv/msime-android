#include "wubi_fixture.h"

#include "msime/capi/wubi.h"

int main(int argc, char **argv) {
    {
        WubiFixture f(argc, argv, "records");
        f.option("input.wubi_mixed_pinyin", 0);
        f.option("input.wubi_code_hint", 0);
        const auto pick = [&f](const std::string &code, const std::string &text) {
            f.enter(code);
            const int at = f.find(text);
            CHECK(at >= 0);
            msime_select(f.s, at);
        };
        const auto listed = [&f](const std::string &code, int count) {
            f.enter(code);
            return join_candidates(f.s, count);
        };
        const auto load = [&f](const std::string &table) { CHECK(msime_load_wubi_dict(f.s, table.c_str()) == 1); };

        f.option("input.wubi_four_code_auto_commit", 0);

        pick("khlg", "跨国");
        pick("khlg", "跨国");
        pick("khlg", "跨国");
        CHECK(listed("khlg", 3) == "中国 | 跨国 | 跑车");

        f.option("frequency_adjustment.wubi_mode", 1);
        pick("khlg", "跨国");
        CHECK(listed("khlg", 3) == "跨国 | 中国 | 跑车");
        load(f.table98);
        CHECK(listed("khlg", 2) == "中国 | 跑车");
        load(f.table86);
        pick("k", "呵");
        CHECK(listed("k", 7) == "中 | 口 | 呵 | 啊 | 吧 | 嘎 | 跨国");
        f.option("frequency_adjustment.wubi_mode", 0);

        f.enter("khlg");
        CHECK(msime_delete_candidate(f.s, "跑车") == 1);
        CHECK(listed("khlg", 3) == "跨国 | 中国 | 贵国");
        load(f.table98);
        CHECK(listed("khlg", 3) == "中国 | 跑车");
        load(f.table86);

        f.enter("k");
        CHECK((msime_candidate_actions(f.s, f.find("中")) & 4) == 0);
        CHECK(msime_delete_candidate(f.s, "中") == 0);

        f.enter("khlg");
        CHECK(msime_fix_candidate(f.s, "贵国", 1) == 1);
        CHECK(listed("khlg", 3) == "贵国 | 跨国 | 中国");
        CHECK(msime_fixed_position(f.s, 0) == 1);
        CHECK(f.enter("khlgw") == "贵国");
        load(f.table98);
        CHECK(listed("khlg", 2) == "中国 | 跑车");
        load(f.table86);
        f.enter("khlg");
        CHECK(msime_fix_candidate(f.s, "贵国", 0) == 1);
        CHECK(listed("khlg", 3) == "跨国 | 中国 | 贵国");
        CHECK(msime_fix_candidate(f.s, "跨国", 5) == 1);
        CHECK(listed("khlg", 3) == "中国 | 贵国 | 跨国");

        f.enter("k");
        CHECK(msime_fix_candidate(f.s, "吧", 2) == 1);
        CHECK(listed("k", 3) == "中 | 吧 | 口");

        CHECK(msime_wubi_add_word(f.s, "wftc", "甲乙丙") == 1);
        CHECK(msime_wubi_add_word(f.s, "wftcx", "甲乙丙") == 0);
        CHECK(msime_wubi_add_word(f.s, "w1", "甲乙丙") == 0);
        CHECK(msime_wubi_add_word(f.s, "", "甲乙丙") == 0);
        CHECK(msime_wubi_add_word(f.s, "ab", "") == 0);
        CHECK(msime_wubi_add_word(f.s, "yyyy", "子丑") == 1);
        f.option("input.wubi_four_code_auto_commit", 1);
        CHECK(f.enter("wftc").empty());
        CHECK(join_candidates(f.s) == "甲乙丙 | 什么");
        load(f.table98);
        CHECK(f.enter("wftc") == "什么");
        load(f.table86);
        CHECK(f.enter("yyyy") == "子丑");
        f.option("input.wubi_four_code_auto_commit", 0);
        CHECK(listed("yy", 1) == "子丑");

        const int before = msime_user_word_count(f.s);
        pick("wq", "爷");
        CHECK(msime_user_word_count(f.s) == before);

        f.option("input.wubi_mixed_pinyin", 1);
        pick("shuishan", "水");
        const int rest = f.find("删");
        CHECK(rest >= 0);
        msime_select(f.s, rest);
        CHECK(msime_user_word_count(f.s) == before + 1);
        CHECK(std::string(msime_user_word_key(f.s, before)) == "shui'shan");

        f.enter("zhong");
        const std::string second = msime_candidate_text(f.s, 1);
        msime_select(f.s, 1);
        f.enter("zhong");
        CHECK(f.first() == second);

        f.enter("hao");
        CHECK(f.first() == "虚");
        const std::string third = msime_candidate_text(f.s, 3);
        CHECK(msime_fix_candidate(f.s, third.c_str(), 1) == 1);
        f.enter("hao");
        CHECK(f.first() == "虚");
        CHECK(std::string(msime_candidate_text(f.s, 1)) == "测试");
        CHECK(std::string(msime_candidate_text(f.s, 2)) == third);
    }
    return report();
}
