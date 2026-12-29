#include "wubi_fixture.h"

int main(int argc, char **argv) {
    {
        WubiFixture f(argc, argv, "wubi_order");
        f.option("input.wubi_mixed_pinyin", 0);
        f.option("input.wubi_code_hint", 0);

        f.enter("k");
        CHECK(join_candidates(f.s, 7) == "中 | 口 | 呀 | 啊 | 吧 | 嘎 | 中国");
        CHECK(f.find("呵") == 7);

        f.enter("wq");
        CHECK(join_candidates(f.s, 7) == "你 | 低 | 爷 | 你好 | 爹妈 | 依然如故 | 您好");

        f.enter("wqv");
        CHECK(join_candidates(f.s) == "你好 | 爹妈 | 依然如故 | 您好");

        f.enter("vbg");
        CHECK(join_candidates(f.s) == "好 | 好弄");

        f.enter("khlg");
        CHECK(join_candidates(f.s, 3) == "中国 | 跨国 | 跑车");

        f.enter("hvhv");
        CHECK(f.only_raw("hvhv"));

        f.option("input.wubi_four_code_auto_commit", 0);
        f.enter("jney");
        CHECK(f.first() == "电脑");
        f.enter("Jney");
        CHECK(f.first() == "电脑");
        CHECK(f.find("Jney") < 0);
        CHECK(std::string(msime_commit_raw(f.s)) == "Jney");

        f.enter("tt");
        CHECK(f.first() == "笔");
        CHECK(msime_load_wubi_dict(f.s, f.table98.c_str()) == 1);
        CHECK(f.raw() == "tt");
        CHECK(f.first() == "秩");
        CHECK(msime_load_wubi_dict(f.s, f.table86.c_str()) == 1);

        CHECK(msime_load_wubi_dict(f.s, "missing.dict") == 0);
        f.enter("khlg");
        CHECK(f.only_raw("khlg"));
        CHECK(msime_load_wubi_dict(f.s, f.table86.c_str()) == 1);
        CHECK(f.first() == "中国");

        f.enter("zq");
        CHECK(f.only_raw("zq"));
        f.option("input.wubi_z_mode", 1);
        CHECK(join_candidates(f.s, 3) == "区 | 隐 | 允");
        f.enter("wqvz");
        CHECK(join_candidates(f.s) == "你好 | 爹妈 | 依然如故 | 您好");
        f.type("a");
        CHECK(f.raw() == "wqvza");
        CHECK(f.only_raw("wqvza"));
        f.enter("kz");
        CHECK(join_candidates(f.s, 4) == "呀 | 啊 | 吧 | 嘎");
        f.enter("zzzz");
        CHECK(f.find("你好") >= 0);
        CHECK(msime_candidate_count(f.s) <= 50);
        f.option("input.wubi_z_mode", 0);
        f.enter("zwq");
        CHECK(f.only_raw("zwq"));

        CHECK(msime_load_wubi_dict(f.s, MSIME_FIXTURE_DIR "/wubi_many_fixture.msd") == 1);
        f.enter("m");
        CHECK(msime_candidate_count(f.s) == 50);
        CHECK(f.first() == "maa甲");
        CHECK(std::string(msime_candidate_text(f.s, 49)) == "mby甲");
    }
    return report();
}
