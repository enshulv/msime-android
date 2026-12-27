#include "support.h"

#include <string>

namespace {

constexpr int kChinese = 0;
constexpr int kEnglish = 1;

void enter(MsimeSession *s, const std::string &keys) {
    msime_clear(s);
    type_letters(s, keys);
}

int find(MsimeSession *s, const std::string &text) {
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (text == msime_candidate_text(s, i)) return i;
    }
    return -1;
}

std::string fix_an_english_word(MsimeSession *s) {
    msime_set_mode(s, kEnglish);
    enter(s, "a");
    CHECK(msime_candidate_count(s) > 3);
    const std::string word = msime_candidate_text(s, 3);
    CHECK(msime_fix_candidate(s, word.c_str(), 2) == 1);
    msime_clear(s);
    msime_set_mode(s, kChinese);
    return word;
}

} // namespace

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "mixed_gate");
        MsimeSession *s = fixture.s;
        const std::string word = fix_an_english_word(s);

        enter(s, "a");
        CHECK(find(s, word) >= 0);

        CHECK(msime_set_option_by_key(s, "utility.mixed_candidates", 0) == 1);
        enter(s, "a");
        CHECK(find(s, word) == -1);
        CHECK(msime_set_option_by_key(s, "utility.mixed_candidates", 1) == 1);

        enter(s, "nihaoa");
        const int whole_words = find(s, "你好");
        CHECK(whole_words >= 0);
        msime_select(s, whole_words);
        CHECK(std::string(msime_raw(s)) == "a");
        CHECK(find(s, word) == -1);
    }
    return report();
}
