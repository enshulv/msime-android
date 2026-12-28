#include "support.h"

#include "msime/lookup/fuzzy.h"

#include <utility>

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "quanpin");
        MsimeSession *s = fixture.s;
        // quanpin word
        type_letters(s, "nihao");
        std::printf("nihao -> %s\n", join_candidates(s, 6).c_str());
        CHECK(has_candidate(s, "你好"));
        CHECK(msime_candidate_text(s, 0) == std::string("你好"));
        {
            std::string committed = msime_select(s, 0);
            CHECK(committed == "你好");
            CHECK(msime_composing(s) == 0);
        }

        // sentence decoding
        msime_clear(s);
        type_letters(s, "woxiangni");
        std::printf("woxiangni -> %s\n", join_candidates(s, 6).c_str());
        CHECK(has_candidate(s, "我想你"));

        // partial candidate leaves remainder
        msime_clear(s);
        type_letters(s, "nihaoshijie");
        std::printf("nihaoshijie -> %s\n", join_candidates(s, 6).c_str());
        {
            // find "你好" candidate and confirm remainder stays
            int count = msime_candidate_count(s);
            int index = -1;
            for (int i = 0; i < count; ++i) {
                if (std::string(msime_candidate_text(s, i)) == "你好") index = i;
            }
            CHECK(index >= 0);
            if (index >= 0) {
                std::string committed = msime_select(s, index);
                CHECK(committed.empty());
                CHECK(std::string(msime_picked_text(s)) == "你好");
                CHECK(std::string(msime_raw(s)) == "shijie");
            }
        }

        for (const auto &[keys, first] : {std::pair<const char *, const char *>{"chuangqianmingyue", "床前明月"},
                                          {"makesi", "马克思"},
                                          {"makesizhu", "马克思祝"},
                                          {"zhonghuaren", "中华人"},
                                          {"zhonghuarenmingongheguo", "中华人民共和国"},
                                          {"xianzai", "现在"},
                                          {"menshizhongguoren", "门是中国人"}}) {
            msime_clear(s);
            type_letters(s, keys);
            std::printf("%s -> %s\n", keys, join_candidates(s, 3).c_str());
            CHECK(msime_candidate_count(s) > 0 && msime_candidate_text(s, 0) == std::string(first));
        }

        // jianpin
        msime_clear(s);
        type_letters(s, "nh");
        std::printf("nh -> %s\n", join_candidates(s, 6).c_str());
        CHECK(has_candidate(s, "你好"));

        // mixed jianpin
        msime_clear(s);
        type_letters(s, "nhao");
        std::printf("nhao -> %s\n", join_candidates(s, 6).c_str());
        CHECK(has_candidate(s, "你好"));

        // partial syllable
        msime_clear(s);
        type_letters(s, "nih");
        std::printf("nih -> %s\n", join_candidates(s, 6).c_str());
        CHECK(has_candidate(s, "你好"));

        // fuzzy
        msime_clear(s);
        msime_set_option(s, 1, 0);
        msime_set_fuzzy(s, msime::kFuzzySSh | msime::kFuzzyInIng);
        type_letters(s, "si");
        std::printf("si (fuzzy) -> %s\n", join_candidates(s, 6).c_str());
        CHECK(has_candidate(s, "是"));
        msime_set_fuzzy(s, 0);
    }
    return report();
}
