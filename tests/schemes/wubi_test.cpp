#include "support.h"

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "wubi");
        MsimeSession *s = fixture.s;
        const std::string dict_dir = fixture.dict_dir;
        // ---------- wubi ----------
        {
            std::string wubi_dict = dict_dir + "/wubi86.msd";
            CHECK(msime_load_wubi_dict(s, wubi_dict.c_str()) == 1);
            msime_clear(s);
            msime_set_scheme(s, 3);
            type_letters(s, "aaad");
            std::printf("wubi aaad -> %s\n", join_candidates(s, 6).c_str());
            CHECK(has_candidate(s, "工期"));
            msime_clear(s);
            type_letters(s, "aaaa");
            std::printf("wubi aaaa -> %s\n", join_candidates(s, 6).c_str());
            CHECK(has_candidate(s, "工"));
            msime_clear(s);
            type_letters(s, "aa");
            std::printf("wubi aa -> %s\n", join_candidates(s, 6).c_str());
            CHECK(has_candidate(s, "式"));
            msime_clear(s);
            msime_set_scheme(s, 0);
        }
    }
    return report();
}
