#include "wubi_fixture.h"

int main(int argc, char **argv) {
    {
        WubiFixture f(argc, argv, "wubi_commit");

        const auto value = [&f](const char *key) {
            int out = -1;
            CHECK(msime_get_option_by_key(f.s, key, &out) == 1);
            return out;
        };
        CHECK(value("input.wubi_mixed_pinyin") == 1);
        CHECK(value("input.wubi_code_hint") == 1);
        f.option("input.wubi_mixed_pinyin", 0);
        f.option("input.wubi_code_hint", 0);
        CHECK(value("input.wubi_z_mode") == 0);
        CHECK(value("input.wubi_four_code_auto_commit") == 1);
        CHECK(value("input.wubi_fifth_code_top_commit") == 1);

        CHECK(f.enter("wftc") == "什么");
        CHECK(f.raw().empty());
        CHECK(msime_backspace(f.s) == 0);
        CHECK(msime_user_word_count(f.s) == 0);
        CHECK(f.enter("eedc") == "朋友");
        CHECK(f.enter("Wftc") == "什么");
        CHECK(f.enter("jney").empty());
        CHECK(f.raw() == "jney");
        CHECK(f.enter("khlg").empty());
        CHECK(f.first() == "中国");

        f.option("input.wubi_four_code_auto_commit", 0);
        CHECK(f.enter("wftc").empty());
        CHECK(f.first() == "什么");
        f.option("input.wubi_four_code_auto_commit", 1);
        CHECK(f.raw() == "wftc");
        CHECK(f.first() == "什么");

        CHECK(f.enter("khlgw") == "中国");
        CHECK(f.raw() == "w");
        f.option("input.wubi_fifth_code_top_commit", 0);
        CHECK(f.enter("khlgw") == "中国");
        CHECK(f.raw() == "w");
        f.option("input.wubi_fifth_code_top_commit", 1);

        CHECK(f.enter("hvhva").empty());
        CHECK(f.raw() == "hvhva");
        CHECK(f.only_raw("hvhva"));

        f.option("input.wubi_z_mode", 1);
        CHECK(f.enter("wftz").empty());
        CHECK(f.raw() == "wftz");
        CHECK(f.first() == "什么");
        CHECK(f.enter("wfzc").empty());
        CHECK(f.first() == "什么");
        CHECK(f.enter("wqvza").empty());
        CHECK(f.raw() == "wqvza");
        f.option("input.wubi_z_mode", 0);

        f.enter("khlg");
        CHECK(msime_pin_candidate(f.s, "跨国") == 1);
        CHECK(f.first() == "跨国");
        CHECK(f.enter("khlgw") == "跨国");

        f.enter("khlg");
        msime_select(f.s, f.find("跑车"));
        f.enter("khlg");
        CHECK(join_candidates(f.s, 3) == "跨国 | 中国 | 跑车");

        CHECK(f.enter("v").empty());
        CHECK(msime_input_letter(f.s, '2') == 0);
        CHECK(msime_input_digit(f.s, '2') == 0);
        CHECK(f.raw() == "v");
        f.enter("vbg");
        CHECK(f.first() == "好");
        f.enter("V1+2");
        CHECK(f.raw() == "v1+2");
        CHECK(f.first() == "3");

        f.enter("rq");
        CHECK(f.only_raw("rq"));
        CHECK(std::string(msime_space(f.s)) == "rq");
        f.enter("wq");
        CHECK(msime_input_letter(f.s, ';') == 0);
        CHECK(msime_input_letter(f.s, '\'') == 0);
        CHECK(f.raw() == "wq");
    }
    return report();
}
