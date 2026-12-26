#include "support.h"

#include <string>

static void enter(MsimeSession *s, const std::string &keys) {
    msime_clear(s);
    type_letters(s, keys);
}

static int first_from(MsimeSession *s, const std::string &source) {
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (msime_candidate_source(s, i) == source) return i;
    }
    return -1;
}

static int listed_at(MsimeSession *s, const std::string &text) {
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (msime_candidate_text(s, i) == text) return i;
    }
    return -1;
}

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "mix_memory_english");
        MsimeSession *s = fixture.s;
        enter(s, "women");
        const int before = first_from(s, "english");
        CHECK(before > 0);
        const std::string word = msime_candidate_text(s, before);
        msime_select(s, static_cast<size_t>(before));
        enter(s, "women");
        CHECK(listed_at(s, word) == (before > 4 ? 4 : before - 1));
        msime_set_option_by_key(s, "frequency_adjustment.mode", 0);
        enter(s, "women");
        CHECK(listed_at(s, word) == before);
    }
    {
        Fixture fixture(argc, argv, "mix_memory_phrase");
        MsimeSession *s = fixture.s;
        msime_add_quick_phrase(s, "nihao", "短语甲");
        enter(s, "nihao");
        CHECK(listed_at(s, "短语甲") == 0);
        msime_select(s, 1);
        enter(s, "nihao");
        CHECK(listed_at(s, "短语甲") == 1);
        msime_select(s, static_cast<size_t>(listed_at(s, "短语甲")));
        enter(s, "nihao");
        CHECK(listed_at(s, "短语甲") == 0);

        msime_set_option_by_key(s, "utility.quick_phrase_frequency", 0);
        enter(s, "nihao");
        msime_select(s, 1);
        enter(s, "nihao");
        CHECK(listed_at(s, "短语甲") == 0);
    }
    return report();
}
