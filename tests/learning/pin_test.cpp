#include "support.h"

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "pin");
        MsimeSession *s = fixture.s;
        // ---------- pin candidate / explicit user word ----------
        {
            msime_clear(s);
            type_letters(s, "shijie");
            CHECK(msime_pin_candidate(s, "师姐") == 1);
            msime_clear(s);
            type_letters(s, "shijie");
            std::printf("pinned shijie -> %s\n", join_candidates(s, 3).c_str());
            CHECK(std::string(msime_candidate_text(s, 0)) == "师姐");
            msime_user_add_word(s, "abc", "测试词");
            CHECK(msime_user_word_count(s) >= 1);
        }
    }
    return report();
}
