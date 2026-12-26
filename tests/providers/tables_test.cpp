#include "support.h"

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "tables");
        MsimeSession *s = fixture.s;
        msime_set_option_by_key(s, "general.emoji_mixed_input", 1);
        // ---------- symbols / emoji / kaomoji tables ----------
        CHECK(msime_symbol_group_count() == 10);
        std::printf("symbol groups: %d, first=%s\n", msime_symbol_group_count(), msime_symbol_group_name(0));
        {
            // Loaded emoji table: pinyin + jianpin + keyword lookups.
            msime_clear(s);
            type_letters(s, "weixiao");
            CHECK(has_candidate(s, "😊"));
            msime_clear(s);
            type_letters(s, "aixin");
            std::printf("aixin -> %s\n", join_candidates(s, 4).c_str());
            msime_clear(s);
            int emoji_count = msime_query_emoji(s, "", 100);
            std::printf("emoji catalog: %d\n", emoji_count);
            CHECK(emoji_count == 100);
            CHECK(msime_query_kaomoji(s, "kaixin", 8) == 8);
            CHECK(std::string(msime_local_result_text(s, 0)) == "(　‘◟ ‘)✧");
            CHECK(std::string(msime_local_result_text(s, 1)) == "\\(≧ω≦)/");
            CHECK(std::string(msime_local_result_text(s, 5)) == "＜（￣︶￣）＞");
        }
    }
    return report();
}
