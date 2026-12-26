#include "support.h"

static std::string at(MsimeSession *s, int index) {
    return msime_candidate_text(s, index);
}

static void submit(MsimeSession *s, const char *source, const char *text, int placement) {
    CHECK(msime_submit_candidate(s, msime_composition_version(s), source, text, "", placement) == 1);
}

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "placement");
        MsimeSession *s = fixture.s;
        msime_set_option_by_key(s, "general.emoji_mixed_input", 1);
        msime_set_option_by_key(s, "general.kaomoji_mixed_input", 1);

        type_letters(s, "nihao");
        submit(s, "ai", "人工词", 1);
        CHECK(at(s, 4) == "人工词");
        submit(s, "ai", "人工词", 0);
        CHECK(at(s, 1) == "人工词");
        submit(s, "cloud", "云词", 0);
        CHECK(at(s, 1) == "云词");
        CHECK(at(s, 2) == "人工词");
        submit(s, "cloud", "人工词", 0);
        CHECK(at(s, 1) == "人工词");
        CHECK(std::string(msime_candidate_source(s, 1)) == "cloud");

        msime_clear(s);
        type_letters(s, "rq");
        submit(s, "cloud", "云词", 0);
        int after_dates = 1;
        while (std::string(msime_candidate_source(s, after_dates)) == "datetime") ++after_dates;
        CHECK(at(s, after_dates) == "云词");

        msime_clear(s);
        msime_set_option_by_key(s, "input.character_set", 1);
        type_letters(s, "nihao");
        const std::string traditional_top = at(s, 0);
        submit(s, "cloud", "国家", 0);
        CHECK(at(s, 0) == traditional_top);
        CHECK(at(s, 1) == "國家");
        msime_clear(s);
        type_letters(s, "guojia");
        const int count = msime_candidate_count(s);
        CHECK(has_candidate(s, "國家"));
        submit(s, "cloud", "国家", 0);
        CHECK(msime_candidate_count(s) == count);
    }
    return report();
}
