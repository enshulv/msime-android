#include "support.h"

#include "msime/modes/japanese.h"

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "japanese");
        MsimeSession *s = fixture.s;
        // ---------- japanese romaji ----------
        {
            auto converted = msime::romaji_to_hiragana("konnichiwa");
            std::printf("romaji konnichiwa -> %s\n", converted.kana.c_str());
            CHECK(converted.kana == "こんにちわ");
            CHECK(msime::hiragana_to_katakana("こんにちは") == "コンニチハ");
            msime_clear(s);
            msime_set_mode(s, 2);
            type_letters(s, "nihongo");
            std::printf("japanese nihongo -> %s\n", join_candidates(s, 3).c_str());
            CHECK(std::string(msime_candidate_text(s, 0)) == "にほんご");
            CHECK(std::string(msime_candidate_text(s, 1)) == "ニホンゴ");
            msime_clear(s);
            msime_set_mode(s, 0);
        }
    }
    return report();
}
