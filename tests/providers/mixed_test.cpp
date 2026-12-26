#include "support.h"

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "mixed");
        MsimeSession *s = fixture.s;
        msime_set_option_by_key(s, "general.emoji_mixed_input", 1);
        // date time keyword
        msime_clear(s);
        type_letters(s, "rq");
        std::printf("rq -> %s\n", join_candidates(s, 4).c_str());
        CHECK(msime_candidate_count(s) > 0);

        // emoji keyword
        msime_clear(s);
        type_letters(s, "weixiao");
        std::printf("weixiao done\n");
        CHECK(has_candidate(s, "😊"));
        std::printf("emoji check done\n");
    }
    return report();
}
