#include "support.h"

static int get(MsimeSession *s, const char *key) {
    int value = -999;
    CHECK(msime_get_option_by_key(s, key, &value) == 1);
    return value;
}

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "options");
        MsimeSession *s = fixture.s;

        struct Row {
            const char *key;
            int id;
            int initial;
        };
        const Row rows[] = {
            {"android.jianpin", 1, 1},
            {"association.sentence_wordlattice", 2, 1},
            {"association.prefix_completion", 3, 1},
            {"general.cn_en_mixed_input", 4, 1},
            {"general.emoji_mixed_input", 5, 1},
            {"general.kaomoji_mixed_input", 6, 1},
            {"utility.date_time_candidates", 7, 1},
            {"utility.quick_phrase_candidates", 8, 1},
            {"utility.v_mode", 9, 1},
            {"android.learning", 10, 1},
            {"android.chinese_punctuation", 11, 1},
            {"android.full_width", 12, 0},
            {"input.character_set", 13, 0},
            {"input.paired_punctuation", 14, 1},
            {"android.uppercase_literal", 15, 1},
            {"android.nine_key_english", 16, 1},
            {"android.helpcode_enabled", 17, 1},
        };
        for (const Row &row : rows) {
            CHECK(get(s, row.key) == row.initial);
            CHECK(msime_set_option_by_key(s, row.key, 1 - row.initial) == 1);
            CHECK(get(s, row.key) == 1 - row.initial);
            CHECK(msime_get_option(s, row.id) == 1 - row.initial);
            msime_set_option(s, row.id, row.initial);
            CHECK(get(s, row.key) == row.initial);
        }

        CHECK(msime_set_option_by_key(s, "android.jianpin", 7) == 1);
        CHECK(get(s, "android.jianpin") == 1);
        msime_set_option_by_key(s, "android.jianpin", -3);
        CHECK(get(s, "android.jianpin") == 0);
        msime_set_option(s, 1, -3);
        CHECK(get(s, "android.jianpin") == 1);

        msime_set_option_by_key(s, "android.fuzzy_rules", 100000);
        CHECK(get(s, "android.fuzzy_rules") == 2047);
        msime_set_option_by_key(s, "android.fuzzy_rules", -1);
        CHECK(get(s, "android.fuzzy_rules") == 0);
        msime_set_option_by_key(s, "input.shuangpin_schema", 99);
        CHECK(get(s, "input.shuangpin_schema") == 8);
        msime_set_option_by_key(s, "android.engine_scheme", -5);
        CHECK(get(s, "android.engine_scheme") == 0);

        CHECK(msime_set_option_by_key(s, "general.unknown", 1) == 0);
        CHECK(msime_set_option_by_key(s, "", 1) == 0);
        CHECK(msime_set_option_by_key(s, nullptr, 1) == 0);
        CHECK(msime_set_option_by_key(nullptr, "android.jianpin", 1) == 0);
        int value = 41;
        CHECK(msime_get_option_by_key(s, "general.unknown", &value) == 0);
        CHECK(value == 41);
        CHECK(msime_get_option_by_key(s, "android.jianpin", nullptr) == 0);
        CHECK(msime_set_option_text_by_key(s, "android.jianpin", "x") == 0);
        CHECK(msime_set_option_text_by_key(s, "android.jianpin", nullptr) == 0);
        CHECK(msime_set_option_text_by_key(nullptr, "android.jianpin", "x") == 0);
        CHECK(msime_get_option_text_by_key(s, "android.jianpin") == nullptr);
        CHECK(msime_get_option_text_by_key(s, nullptr) == nullptr);
        CHECK(msime_get_option(s, 0) == 0);
        CHECK(msime_get_option(s, 18) == 0);
        msime_set_option(s, 0, 1);
        CHECK(get(s, "android.engine_scheme") == 0);

        msime_set_scheme(s, 9);
        CHECK(msime_input_digit(s, '6') == 0);
        type_letters(s, "ni");
        CHECK(std::string(msime_preedit(s)) == "ni");
        CHECK(msime_candidate_count(s) > 0);
        msime_set_scheme(s, 0);

        type_letters(s, "ni");
        CHECK(msime_set_option_by_key(s, "android.engine_scheme", 1) == 1);
        CHECK(msime_composing(s) == 0);
        msime_set_option_by_key(s, "android.engine_scheme", 2);
        type_digits(s, "64");
        const std::string nine = join_candidates(s, 8);
        msime_set_option_by_key(s, "android.key_grid", 1);
        CHECK(msime_composing(s) == 1);
        CHECK(join_candidates(s, 8) != nine);
    }
    return report();
}
