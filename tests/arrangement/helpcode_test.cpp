#include "support.h"

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "helpcode");
        MsimeSession *s = fixture.s;
        const std::string dict_dir = fixture.dict_dir;
        // ---------- helpcode (shape-code) filtering ----------
        {
            std::string table_path = dict_dir + "/../helpcode/ziranma.txt";
            CHECK(msime_set_helpcode(s, table_path.c_str()) == 1);
            CHECK(msime_set_option_by_key(s, "helpcode.quanpin_helpcode", 1) == 1);
            // 全拼 + 单码大写：阿(ek) -> aE 优先「阿」
            msime_clear(s);
            type_letters(s, "aE");
            std::printf("helpcode aE -> %s\n", join_candidates(s, 4).c_str());
            CHECK(std::string(msime_candidate_text(s, 0)) == "阿");
            // 全拼 + 双码大写：aEK 严格筛出「阿」
            msime_clear(s);
            type_letters(s, "aEK");
            std::printf("helpcode aEK -> %s\n", join_candidates(s, 4).c_str());
            CHECK(std::string(msime_candidate_text(s, 0)) == "阿");
            CHECK(msime_candidate_count(s) == 1);
            // 词组：阿姨 ayiE（单码优先首字）
            msime_clear(s);
            type_letters(s, "ayiE");
            std::printf("helpcode ayiE -> %s\n", join_candidates(s, 4).c_str());
            CHECK(has_candidate(s, "阿姨"));
            CHECK(std::string(msime_candidate_text(s, 0)) == "阿姨");
            msime_clear(s);
            type_letters(s, "AEK");
            CHECK(std::string(msime_candidate_text(s, 0)) == "AEK");
            CHECK(std::string(msime_candidate_source(s, 0)) == "raw");
            CHECK(std::string(msime_candidate_text(s, 1)) == "阿");
            // 取消辅助码后恢复正常
            msime_clear(s);
            type_letters(s, "aE");
            std::printf("helpcode aE (no table) -> %s\n", join_candidates(s, 4).c_str());
            CHECK(msime_set_helpcode(s, "") == 0);
            msime_clear(s);
            type_letters(s, "aE");
        }
    }
    {
        Fixture fixture(argc, argv, "helpcode_common_words");
        MsimeSession *s = fixture.s;
        const std::string tables = std::string(fixture.dict_dir) + "/../helpcode/";
        CHECK(msime_set_option_by_key(s, "helpcode.quanpin_helpcode", 1) == 1);
        CHECK(msime_set_helpcode(s, (tables + "xiaohe.txt").c_str()) == 1);
        msime_clear(s);
        type_letters(s, "zhongguoK");
        CHECK(std::string(msime_candidate_text(s, 0)) == "中国");
        msime_clear(s);
        type_letters(s, "niR");
        const auto rank = [s](const std::string &text) {
            const int count = msime_candidate_count(s);
            for (int i = 0; i < count; ++i) {
                if (text == msime_candidate_text(s, i)) return i;
            }
            return count;
        };
        CHECK(rank("拟") < msime_candidate_count(s));
        for (const char *rare : {"擬", "儗", "懝"})
            CHECK(rank("拟") < rank(rare) || rank(rare) == msime_candidate_count(s));
    }
    return report();
}
