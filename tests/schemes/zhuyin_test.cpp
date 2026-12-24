#include "support.h"

#include "msime/schemes/zhuyin.h"

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "zhuyin");
        MsimeSession *s = fixture.s;
        const std::string dict_dir = fixture.dict_dir;
        // ---------- zhuyin (Dachen bopomofo) ----------
        {
            CHECK(msime::dachen_symbol('s') == "ㄋ");
            CHECK(msime::dachen_symbol('u') == "ㄧ");
            CHECK(msime::dachen_symbol('3') == "");
            CHECK(msime::dachen_is_tone_key('3'));
            auto parsed = msime::parse_dachen("su3");
            CHECK(parsed.syllables.size() == 1);
            CHECK(parsed.syllables.size() == 1 && parsed.syllables[0].text == "ㄋㄧˇ");
            CHECK(parsed.display() == "ㄋㄧˇ");
            std::string zhuyin_dict = dict_dir + "/zhuyin.dict";
            CHECK(msime_load_zhuyin_dict(s, zhuyin_dict.c_str()) == 1);
            msime_clear(s);
            msime_set_scheme(s, 4);
            type_letters(s, "su3");
            std::printf("zhuyin su3 -> %s\n", join_candidates(s, 6).c_str());
            CHECK(has_candidate(s, "你"));
            {
                std::string committed = msime_select(s, 0);
                CHECK(committed == "你");
            }
            // First-tone syllable without tone mark: ㄅㄚ -> 八
            msime_clear(s);
            type_letters(s, "18");
            std::printf("zhuyin 18 -> %s\n", join_candidates(s, 6).c_str());
            CHECK(has_candidate(s, "八"));
            // Multi-syllable word: ㄋㄧˇ ㄏㄠˇ = su3 cl3
            msime_clear(s);
            type_letters(s, "su3cl3");
            std::printf("zhuyin su3cl3 -> %s\n", join_candidates(s, 6).c_str());
            CHECK(has_candidate(s, "你好"));
            // Partial input: ㄋ (s) shows candidates starting with ㄋ
            msime_clear(s);
            type_letters(s, "s");
            std::printf("zhuyin s -> %s\n", join_candidates(s, 4).c_str());
            CHECK(msime_candidate_count(s) > 0);
            msime_clear(s);
            msime_set_scheme(s, 0);
        }
    }
    return report();
}
