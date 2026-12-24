#include "support.h"

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "shuangpin_session");
        MsimeSession *s = fixture.s;
        // ---------- shuangpin session ----------
        msime_clear(s);
        msime_set_grid(s, 0);
        msime_set_scheme(s, 1);
        msime_set_shuangpin(s, 0);
        type_letters(s, "nihc"); // xiaohe: ni + hao ( hc )
        std::printf("shuangpin nihc -> %s\n", join_candidates(s, 6).c_str());
        CHECK(has_candidate(s, "你好"));
    }
    return report();
}
