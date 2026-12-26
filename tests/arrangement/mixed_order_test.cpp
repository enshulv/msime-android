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
        msime_set_option_by_key(s, "general.emoji_mixed_input", 1);
        msime_set_option_by_key(s, "general.kaomoji_mixed_input", 1);

        struct Case {
            const char *input;
            const char *key;
            const char *source;
        };
        const Case cases[] = {
            {"weixiao", "general.emoji_mixed_input", "emoji"},  {"weixiao", "general.kaomoji_mixed_input", "kaomoji"},
            {"rq", "utility.date_time_candidates", "datetime"}, {"rq", "utility.quick_phrase_candidates", "phrase"},
            {"Nih", "android.uppercase_literal", "raw"},        {"hel", "general.cn_en_mixed_input", "english"}};
        for (const Case &item : cases) {
            msime_set_option_by_key(s, "general.cn_en_mixed_input_min_chars",
                                    std::strcmp(item.source, "english") ? 5 : 1);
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
        CHECK(std::string(msime_candidate_text(s, 0)) == "短语甲");
        CHECK(std::string(msime_candidate_source(s, 1)) == "jianpin");
        CHECK(std::string(msime_candidate_text(s, 2)) == "2026年3月7日");
    }
    return report();
}
