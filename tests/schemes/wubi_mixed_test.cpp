#include "wubi_fixture.h"

int main(int argc, char **argv) {
    {
        WubiFixture f(argc, argv, "wubi_mixed");

        f.option("input.wubi_mixed_pinyin", 0);
        f.option("input.wubi_code_hint", 0);
        f.enter("nihao");
        CHECK(f.only_raw("nihao"));
        f.option("input.wubi_mixed_pinyin", 1);
        CHECK(f.first() == "你好");

        f.enter("zhong");
        CHECK(f.first() == "中");

        f.enter("hao");
        CHECK(f.first() == "虚");
        CHECK(f.find("好") > 0);
        f.enter("wo");
        CHECK(f.first() == "伙");
        CHECK(f.find("我") > 0);

        f.enter("wq");
        CHECK(join_candidates(f.s, 4) == "你 | 低 | 爷 | 你好");
        int seen = 0;
        for (int i = 0; i < msime_candidate_count(f.s); ++i) seen += std::string(msime_candidate_text(f.s, i)) == "你";
        CHECK(seen == 1);

        f.enter("nihao");
        CHECK(std::string(msime_select(f.s, f.find("你"))) == "你");
        CHECK(f.raw() == "hao");
        CHECK(f.first() == "虚");
        CHECK(std::string(msime_select(f.s, 0)) == "虚");
        CHECK(f.raw().empty());

        CHECK(f.enter("wftc") == "什么");
        CHECK(f.enter("khlgw") == "中国");
        f.option("input.wubi_fifth_code_top_commit", 0);
        CHECK(f.enter("khlgw").empty());
        CHECK(f.raw() == "khlgw");
        f.option("input.wubi_fifth_code_top_commit", 1);
        CHECK(f.enter("nihao").empty());
        CHECK(f.raw() == "nihao");

        f.enter("nihao");
        CHECK(std::string(msime_select(f.s, f.find("你"))) == "你");
        CHECK(f.type("x").empty());
        CHECK(f.raw() == "haox");
        CHECK(f.first() == "测试");
        CHECK(f.type("a").empty());
        CHECK(f.raw() == "haoxa");

        std::string long_input;
        while (long_input.size() < 32) long_input += "nihao";
        long_input.resize(32);
        CHECK(f.enter(long_input).empty());
        CHECK(f.raw() == long_input);
        const std::string top = f.first();
        const std::string committed = f.type("w");
        CHECK(committed == top);
        CHECK(!committed.empty());
        CHECK(f.raw() == "w");

        f.option("association.sentence_wordlattice", 0);
        std::string partial_input;
        while (partial_input.size() < 32) partial_input += "nihao";
        partial_input.resize(32);
        CHECK(f.enter(partial_input).empty());
        const int consumed = msime_candidate_consumed(f.s, 0);
        CHECK(consumed > 0 && consumed < 32);
        const std::string leading = f.first();
        CHECK(f.type("w") == leading);
        CHECK(f.raw() == partial_input.substr(static_cast<size_t>(consumed)) + "w");
        f.option("association.sentence_wordlattice", 1);

        f.enter("zq");
        const std::string pinyin_first = f.first();
        f.option("input.wubi_z_mode", 1);
        CHECK(f.first() == pinyin_first);
        CHECK(f.find("区") > 0);
        CHECK(f.first() != "区");
        f.option("input.wubi_z_mode", 0);

        f.enter("zhong");
        CHECK(f.annotation("中") != "khk");
        f.option("input.wubi_code_hint", 1);
        CHECK(f.annotation("中") == "khk");
        f.enter("wo");
        CHECK(f.annotation("我") == "trnt");
        CHECK(f.annotation("伙") != "wo");
        f.enter("nihao");
        CHECK(f.annotation("你好") == "wqvb");
        f.option("input.wubi_mixed_pinyin", 0);
        f.enter("q");
        CHECK(f.annotation("我") != "trnt");
        f.option("input.wubi_mixed_pinyin", 1);
        CHECK(msime_load_wubi_dict(f.s, f.table98.c_str()) == 1);
        f.enter("wo");
        CHECK(f.annotation("我") == "trny");

        CHECK(msime_user_add_word(f.s, "chong'dian'bao", "充电宝") == 1);
        CHECK(f.enter("chon").empty());
        CHECK(f.raw() == "chon");
        CHECK(f.find("充电宝") >= 0);

        CHECK(msime_load_wubi_dict(f.s, "missing.dict") == 0);
        f.enter("nihao");
        CHECK(f.first() == "你好");
        CHECK(f.annotation("你好") != "wqvb");
    }
    return report();
}
