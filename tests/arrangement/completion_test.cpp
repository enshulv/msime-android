#include "support.h"

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "completion");
        MsimeSession *s = fixture.s;
        // ---------- long-word prefix completion ----------
        {
            msime_clear(s);
            type_letters(s, "zhonghuarenmin");
            std::printf("zhonghuarenmin -> %s\n", join_candidates(s, 4).c_str());
            CHECK(has_candidate(s, "中华人民共和国"));
            CHECK(std::string(msime_candidate_text(s, 0)) == "中华人民");
            CHECK(std::string(msime_candidate_text(s, 1)) == "中华人民共和国");

            msime_clear(s);
            type_letters(s, "chuangqianmingyue");
            std::printf("chuangqianmingyue -> %s\n", join_candidates(s, 4).c_str());
            CHECK(std::string(msime_candidate_text(s, 0)) == "床前明月");
            CHECK(std::string(msime_candidate_text(s, 1)) == "床前明月光");

            msime_clear(s);
            type_letters(s, "makesizhu");
            std::printf("makesizhu -> %s\n", join_candidates(s, 4).c_str());
            CHECK(has_candidate(s, "马克思主义"));
        }
    }
    return report();
}
