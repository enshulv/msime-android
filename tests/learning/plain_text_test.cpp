#include "support.h"

#include "msime/learning/user_dictionary.h"

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "plain_text");
        MsimeSession *s = fixture.s;
        type_letters(s, "nihao");

        const unsigned long long version = msime_composition_version(s);
        CHECK(msime_submit_candidate(s, version, "cloud", "x\ty\nz", "", 0) == 0);
        CHECK(msime_submit_candidate(s, version, "cloud", "好", "a\nb", 0) == 0);
        CHECK(msime_submit_candidate(s, version, "cloud", "\xff\xfe", "", 0) == 0);
        CHECK(msime_submit_candidate(s, version, "cloud", "好", "\xed\xa0\x80", 0) == 0);
        CHECK(msime_submit_candidate(s, version, "cloud", "\xc0\xaf", "", 0) == 0);
        CHECK(msime_submit_candidate(s, version, "cloud", "𠮷😀", "注", 0) == 1);

        CHECK(msime_user_add_word(s, "ni'hao", "a\tb") == 0);
        CHECK(msime_user_add_word(s, "ni\nhao", "好") == 0);
        CHECK(msime_user_add_word(s, "ni'hao", "\xff") == 0);
        CHECK(msime_user_word_count(s) == 0);
        CHECK(msime_user_add_word(s, "ni'hao", "拟好") == 1);
    }
    msime::UserDictionary user;
    user.add("a", "b\nc", 1);
    user.pin("a\tb", "c");
    CHECK(user.empty());
    return report();
}
