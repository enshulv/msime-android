#include "mode_support.h"

int main(int argc, char **argv) {
    Fixture fixture(argc, argv, "mode_entry");
    MsimeSession *s = fixture.s;
    CHECK(std::string(msime_available_modes(s)).find('V') != std::string::npos);
    CHECK(msime_enter_mode(s, 'V') == 1);
    CHECK(std::string(msime_preedit(s)) == "V");
    CHECK(msime_candidate_count(s) == 0);
    CHECK(msime_active_mode(s) == 'V');
    CHECK(msime_enter_mode(s, 'V') == 0);
    CHECK(msime_input_digit(s, '5') == 1);
    CHECK(by_mode(s));

    msime_clear(s);
    CHECK(msime_active_mode(s) == 0);
    CHECK(msime_enter_mode(s, 'Q') == 0);
    CHECK(msime_composing(s) == 0);

    msime_set_scheme(s, 2);
    CHECK(msime_enter_mode(s, 'V') == 1);
    CHECK(msime_input_digit(s, '8') == 1);
    CHECK(by_mode(s));

    msime_set_scheme(s, 4);
    CHECK(std::string(msime_available_modes(s)).empty());
    CHECK(msime_enter_mode(s, 'V') == 0);

    msime_set_scheme(s, 0);
    msime_set_mode(s, 1);
    CHECK(std::string(msime_available_modes(s)).empty());
    CHECK(msime_enter_mode(s, 'V') == 0);
    msime_set_mode(s, 0);

    msime_set_option_by_key(s, "utility.v_mode", 0);
    CHECK(std::string(msime_available_modes(s)).find('V') == std::string::npos);
    msime_set_option_by_key(s, "utility.v_mode", 1);

    msime_set_scheme(s, 1);
    enter_keys(s, "niV");
    CHECK(!by_mode(s));
    bool selected_part = false;
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (msime_candidate_consumed(s, i) != 2) continue;
        msime_select(s, i);
        selected_part = true;
        break;
    }
    CHECK(selected_part);
    CHECK(std::string(msime_raw(s)) == "v");
    CHECK(msime_input_digit(s, '1') == 0);
    CHECK(!by_mode(s));
    CHECK(msime_active_mode(s) == 0);
    msime_set_scheme(s, 0);

    msime_clear(s);
    CHECK(std::string(msime_enter(s)) == "");
    enter_keys(s, "nihao");
    CHECK(std::string(msime_enter(s)) == "你好");
    const auto as_typed = [s](const std::string &word) {
        msime_clear(s);
        for (char ch : word) msime_input_letter_as_typed(s, ch);
        msime_reading_count(s);
        return msime_reading_taken_by_mode(s);
    };
    for (const std::string word : {"Yes", "Us", "See", "Kate", "Run", "Vim"}) {
        CHECK(as_typed(word) == 0);
        CHECK(word == msime_candidate_text(s, 0));
        CHECK(word == msime_space(s));
        as_typed(word);
        CHECK(word == msime_enter(s));
    }
    enter_keys(s, "Yes");
    CHECK(std::string(msime_enter(s)) == "Yes");
    const auto takes_y = [s] {
        CHECK(msime_input_letter(s, 'Y') == 1);
        msime_reading_count(s);
        CHECK(msime_reading_taken_by_mode(s) == 1);
        msime_clear(s);
        CHECK(msime_enter_mode(s, 'Y') == 1);
        msime_reading_count(s);
        CHECK(msime_reading_taken_by_mode(s) == 1);
        msime_clear(s);
    };
    as_typed("Ye");
    msime_backspace(s);
    msime_backspace(s);
    CHECK(msime_composing(s) == 0);
    takes_y();
    as_typed("Yes");
    msime_space(s);
    takes_y();
    as_typed("Yes");
    msime_enter(s);
    takes_y();
    msime_set_option_by_key(s, "utility.r_mode", 1);
    as_typed("Rka");
    CHECK(msime_active_mode(s) == 0);
    CHECK(std::string(msime_enter(s)) == "Rka");
    CHECK(msime_enter_mode(s, 'R') == 1);
    CHECK(msime_input_letter(s, 'k') == 1);
    CHECK(msime_active_mode(s) == 'R');
    msime_clear(s);
    msime_set_option_by_key(s, "android.uppercase_literal", 0);
    CHECK(as_typed("Yes") == 1);
    return report();
}
