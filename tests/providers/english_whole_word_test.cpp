#include "support.h"

#include <string>

static int place_of(MsimeSession *s, const std::string &word) {
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (std::string(msime_candidate_source(s, i)) != "english") continue;
        std::string text = msime_candidate_text(s, i);
        for (char &ch : text) ch = ch >= 'A' && ch <= 'Z' ? static_cast<char>(ch - 'A' + 'a') : ch;
        if (text == word) return i;
    }
    return -1;
}

static void enter(MsimeSession *s, const std::string &keys) {
    msime_clear(s);
    type_letters(s, keys);
}

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "english_whole_word");
        MsimeSession *s = fixture.s;

        for (const char *word : {"app", "wifi", "good"}) {
            enter(s, word);
            CHECK(place_of(s, word) >= 0);
        }
        enter(s, "alph");
        CHECK(place_of(s, "alpha") == -1);
        enter(s, "a");
        CHECK(place_of(s, "a") == -1);

        CHECK(msime_set_option_by_key(s, "general.emoji_mixed_input", 0) == 1);
        enter(s, "me");
        CHECK(place_of(s, "me") == 5);
        CHECK(msime_set_option_by_key(s, "general.cn_en_mixed_input_min_chars", 1) == 1);
        enter(s, "me");
        CHECK(place_of(s, "me") >= 0 && place_of(s, "me") < 5);
        CHECK(msime_set_option_by_key(s, "general.cn_en_mixed_input_min_chars", 5) == 1);
    }
    return report();
}
