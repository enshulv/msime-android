#include "mode_support.h"
#include "msime/capi/punctuation.h"

#include <cstring>

namespace {

struct Entry {
    const char *option;
    const char *keys;
};

constexpr Entry kModes[] = {
    {"utility.quick_phrase", "Kyx"}, {"utility.date_time_mode", "Trq"}, {"utility.radical_mode", "Uririri"},
    {"utility.emoji_mode", "Exl"},   {"utility.kaomoji_mode", "Mhx"},   {"utility.symbol_mode", "Sxl"},
    {"utility.y_mode", "Yhel"},      {"utility.r_mode", "Rka"},         {"utility.v_mode", "V12"},
    {"utility.jianpin_mode", "Jnu"},
};

std::string punctuate(MsimeSession *s, char mark) {
    msime_punctuation_press(s, mark, "", "", 0, 0);
    return msime_edit_insert(s);
}

void punctuation(MsimeSession *s) {
    enter_keys(s, "Sxl");
    CHECK(punctuate(s, ',') == "α，");
    CHECK(msime_composing(s) == 0);
    enter_keys(s, "Kqq");
    CHECK(punctuate(s, ',') == "Kqq，");
    CHECK(msime_composing(s) == 0);
    enter_keys(s, "V1+2*3");
    CHECK(punctuate(s, '?') == "7？");
    CHECK(msime_composing(s) == 0);
}

void settings_and_scheme_changes_drop_the_composition(MsimeSession *s) {
    CHECK(msime_set_option_by_key(s, "utility.r_mode", 1) == 1);
    for (const Entry &mode : kModes) {
        msime_set_scheme(s, std::strcmp(mode.option, "utility.jianpin_mode") == 0 ? 1 : 0);
        enter_keys(s, mode.keys);
        CHECK(by_mode(s));
        CHECK(msime_set_option_by_key(s, mode.option, 0) == 1);
        if (msime_composing(s) != 0) {
            std::printf("FAIL %s keeps the composition when turned off\n", mode.option);
            ++g_failures;
        }
        msime_set_option_by_key(s, mode.option, 1);
    }
    msime_set_scheme(s, 0);
    enter_keys(s, "Sxl");
    msime_set_scheme(s, 1);
    CHECK(msime_composing(s) == 0);
    msime_set_scheme(s, 0);
    enter_keys(s, "Sxl");
    msime_set_mode(s, 1);
    CHECK(msime_composing(s) == 0);
    msime_set_mode(s, 0);
}

void mode_results_are_not_learned(MsimeSession *s) {
    msime_add_quick_phrase(s, "yx", "name@example.com");
    const int before = msime_user_word_count(s);
    for (const char *keys : {"Kyx", "Trq", "Uririri", "Exl", "Mhaixiu", "Sxl", "V123"}) {
        enter_keys(s, keys);
        CHECK(msime_candidate_count(s) > 0);
        CHECK(!std::string(msime_space(s)).empty());
    }
    CHECK(msime_user_word_count(s) == before);
}

void a_date_menu_list_closes_back_to_the_candidates(MsimeSession *s) {
    msime_set_option_by_key(s, "utility.date_time_menu", 1);
    enter_keys(s, "riqi");
    int entry = -1;
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (std::string(msime_candidate_source(s, i)) == "datemenu") entry = i;
    }
    CHECK(entry >= 0);
    if (entry >= 0) {
        CHECK(std::string(msime_select(s, entry)).empty());
        CHECK(std::string(msime_candidate_text(s, 0)) == "2026年12月24日");
        CHECK(msime_listing_open(s) == 1);
        CHECK(msime_close_listing(s) == 1);
        CHECK(msime_listing_open(s) == 0);
        CHECK(std::string(msime_raw(s)) == "riqi");
        CHECK(std::string(msime_candidate_source(s, entry)) == "datemenu");
        CHECK(msime_close_listing(s) == 0);
        CHECK(msime_composing(s) == 1);
    }
    msime_set_option_by_key(s, "utility.date_time_menu", 0);
}

void traditional_output(MsimeSession *s) {
    msime_add_quick_phrase(s, "fa", "头发");
    CHECK(msime_set_option_by_key(s, "input.character_set", 1) == 1);
    enter_keys(s, "Kfa");
    CHECK(std::string(msime_space(s)) == "头发");
    enter_keys(s, "V2");
    CHECK(std::string(msime_space(s)) == "貳");
    msime_set_option_by_key(s, "input.character_set", 0);
}

} // namespace

int main(int argc, char **argv) {
    Fixture fixture(argc, argv, "spec_rows");
    MsimeSession *s = fixture.s;
    msime_set_fixed_time(s, 2026, 12, 24, 14, 5, 9, 4);
    msime_set_option_by_key(s, "utility.emoji_mode", 1);
    msime_set_option_by_key(s, "utility.kaomoji_mode", 1);
    punctuation(s);
    settings_and_scheme_changes_drop_the_composition(s);
    mode_results_are_not_learned(s);
    a_date_menu_list_closes_back_to_the_candidates(s);
    traditional_output(s);
    return report();
}
