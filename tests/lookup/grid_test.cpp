#include "support.h"

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "grid");
        MsimeSession *s = fixture.s;
        // ---------- nine key ----------
        msime_clear(s);
        msime_set_scheme(s, 2);
        msime_set_grid(s, 0);
        std::printf("before ninekey\n");
        type_digits(s, "64426");
        std::printf("ninekey 64426 -> %s\n", join_candidates(s, 6).c_str());
        CHECK(has_candidate(s, "你好"));
        {
            std::string committed = msime_select(s, 0);
            CHECK(committed == "你好");
        }

        // nine key partial
        msime_clear(s);
        type_digits(s, "64");
        std::printf("ninekey 64 -> %s\n", join_candidates(s, 6).c_str());
        CHECK(has_candidate(s, "你"));

        // nine key leftover consumption: 你好世界 = 644264937534
        msime_clear(s);
        type_digits(s, "64426744543");
        std::printf("ninekey 64426744543 -> %s\n", join_candidates(s, 6).c_str());
        {
            int count = msime_candidate_count(s);
            int index = -1;
            for (int i = 0; i < count; ++i) {
                if (std::string(msime_candidate_text(s, i)) == "你好") index = i;
            }
            CHECK(index >= 0);
            std::string committed = msime_select(s, index);
            CHECK(committed.empty());
            CHECK(std::string(msime_picked_text(s)) == "你好");
            CHECK(std::string(msime_raw(s)) == "744543");
        }

        // 14 key
        msime_clear(s);
        msime_set_grid(s, 1);
        type_letters(s, "bugao"); // ni'hao / bu'hao under 14-key encoding
        std::printf("14key bugao -> %s\n", join_candidates(s, 6).c_str());
        CHECK(has_candidate(s, "你好"));
    }
    return report();
}
