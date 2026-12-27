#include "mode_support.h"

namespace {

constexpr int kNineKey = 2;

int active(MsimeSession *s) {
    return msime_active_mode(s);
}

void precise_grid_letters_are_spelling(MsimeSession *s) {
    msime_set_scheme(s, kNineKey);
    for (char letter : std::string("KTUSYRV")) {
        msime_clear(s);
        CHECK(msime_input_letter(s, letter) == 1);
        msime_input_digit(s, '4');
        msime_input_digit(s, '4');
        if (active(s) != 0 || by_mode(s)) {
            std::printf("FAIL precise %c entered a mode on the grid\n", letter);
            ++g_failures;
        }
    }
    msime_set_scheme(s, 0);
}

void the_menu_still_opens_modes_on_the_grid(MsimeSession *s) {
    msime_set_scheme(s, kNineKey);
    msime_clear(s);
    CHECK(msime_enter_mode(s, 'S') == 1);
    CHECK(active(s) == 'S');
    msime_input_letter(s, 'x');
    msime_input_letter(s, 'l');
    CHECK(active(s) == 'S');
    CHECK(std::string(msime_candidate_text(s, 0)) == "α");
    CHECK(msime_backspace(s) == 1);
    CHECK(std::string(msime_preedit(s)) == "Sx");
    CHECK(msime_backspace(s) == 1);
    CHECK(msime_backspace(s) == 1);
    CHECK(msime_composing(s) == 0);
    CHECK(active(s) == 0);
    msime_set_scheme(s, 0);
}

void the_engine_names_the_mode(MsimeSession *s) {
    enter_keys(s, "Sxl");
    CHECK(active(s) == 'S');
    enter_keys(s, "v1");
    CHECK(active(s) == 'V');
    enter_keys(s, "vip");
    CHECK(active(s) == 0);
    CHECK(msime_set_option_by_key(s, "utility.r_mode", 1) == 1);
    enter_keys(s, "Rka");
    CHECK(active(s) == 'R');
    enter_keys(s, "nihao");
    CHECK(active(s) == 0);
}

void phrases_are_shown_even_when_a_glyph_is_missing(MsimeSession *s) {
    msime_add_quick_phrase(s, "sd", "收到👍");
    msime_set_glyph_probe(s, [](void *, const char *) { return 0; }, nullptr);
    CHECK_LIST(s, "Ksd", "收到👍");
    CHECK_LIST(s, "Sxl");
    msime_set_glyph_probe(s, nullptr, nullptr);
}

int date_entry(MsimeSession *s) {
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (std::string(msime_candidate_source(s, i)) == "datemenu") return i;
    }
    return -1;
}

void opens_the_date_list(MsimeSession *s) {
    const int entry = date_entry(s);
    CHECK(entry >= 0);
    if (entry < 0) return;
    CHECK(std::string(msime_select(s, entry)).empty());
    CHECK(msime_listing_open(s) == 1);
    CHECK(std::string(msime_candidate_text(s, 1)) == "2026-12-24");
}

void the_date_menu_works_on_the_grid_and_under_japanese(MsimeSession *s) {
    msime_set_option_by_key(s, "utility.date_time_menu", 1);
    msime_set_scheme(s, kNineKey);
    msime_clear(s);
    for (char digit : std::string("7474")) msime_input_digit(s, digit);
    opens_the_date_list(s);
    msime_set_scheme(s, 0);
    msime_set_mode(s, 2);
    enter_keys(s, "Rriqi");
    opens_the_date_list(s);
    msime_set_mode(s, 0);
    msime_set_option_by_key(s, "utility.date_time_menu", 0);
}

} // namespace

int main(int argc, char **argv) {
    Fixture fixture(argc, argv, "mode_state");
    MsimeSession *s = fixture.s;
    msime_set_fixed_time(s, 2026, 12, 24, 14, 5, 9, 4);
    precise_grid_letters_are_spelling(s);
    the_menu_still_opens_modes_on_the_grid(s);
    the_engine_names_the_mode(s);
    phrases_are_shown_even_when_a_glyph_is_missing(s);
    the_date_menu_works_on_the_grid_and_under_japanese(s);
    return report();
}
