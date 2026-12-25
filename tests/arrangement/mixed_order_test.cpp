#include "support.h"

#include <cstring>
#include <vector>

static std::vector<std::string> texts_without(MsimeSession *s, const char *source) {
    std::vector<std::string> out;
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (std::strcmp(msime_candidate_source(s, i), source) != 0) out.push_back(msime_candidate_text(s, i));
    }
    return out;
}

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "mixed_order");
        MsimeSession *s = fixture.s;
        msime_set_fixed_time(s, 2026, 3, 7, 9, 5, 4, 6);
        msime_add_quick_phrase(s, "rq", "短语甲");

        struct Case {
            const char *input;
            const char *key;
            const char *source;
        };
        const Case cases[] = {
            {"weixiao", "general.emoji_mixed_input", "emoji"},  {"weixiao", "general.kaomoji_mixed_input", "kaomoji"},
            {"rq", "utility.date_time_candidates", "datetime"}, {"rq", "utility.quick_phrase_candidates", "phrase"},
            {"Nihao", "android.uppercase_literal", "raw"},      {"hel", "general.cn_en_mixed_input", "english"}};
        for (const Case &item : cases) {
            msime_clear(s);
            type_letters(s, item.input);
            const std::vector<std::string> with = texts_without(s, item.source);
            CHECK(static_cast<size_t>(msime_candidate_count(s)) > with.size());
            msime_set_option_by_key(s, item.key, 0);
            msime_clear(s);
            type_letters(s, item.input);
            const std::vector<std::string> without = texts_without(s, item.source);
            CHECK(static_cast<size_t>(msime_candidate_count(s)) == without.size());
            CHECK(without == with);
            msime_set_option_by_key(s, item.key, 1);
        }

        msime_clear(s);
        type_letters(s, "rq");
        CHECK(std::string(msime_candidate_text(s, 0)) == "2026年3月7日");
        int phrase = -1;
        int first_word = -1;
        for (int i = 0; i < msime_candidate_count(s); ++i) {
            if (std::string(msime_candidate_text(s, i)) == "短语甲") phrase = i;
            if (first_word < 0 && std::string(msime_candidate_source(s, i)) == "jianpin") first_word = i;
        }
        CHECK(first_word == 3);
        CHECK(phrase > first_word);
    }
    return report();
}
