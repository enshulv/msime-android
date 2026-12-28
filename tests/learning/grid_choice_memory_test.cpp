#include "grid_fixture.h"

#include "msime/capi/nine_key.h"

using grid_fixture::typed;

namespace {

int position(MsimeSession *s, const std::string &text) {
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (text == msime_candidate_text(s, i)) return i;
    }
    return -1;
}

std::string first(MsimeSession *s, const std::string &keys) {
    typed(s, keys);
    return msime_candidate_count(s) > 0 ? msime_candidate_text(s, 0) : "";
}

void lock(MsimeSession *s, const std::string &reading) {
    for (int i = 0; i < msime_grid_choice_count(s); ++i) {
        if (reading == msime_grid_choice_text(s, i)) {
            msime_grid_choose(s, i);
            return;
        }
    }
    CHECK(!"the left column offers the reading");
}

void select(MsimeSession *s, const std::string &text) {
    const int at = position(s, text);
    CHECK(at >= 0);
    const std::string committed = msime_select(s, at);
    CHECK_TEXT(committed.empty() ? std::string(msime_picked_text(s)) : committed, text);
}

void without_frequency_adjustment(MsimeSession *s) {
    CHECK(msime_set_option_by_key(s, "frequency_adjustment.mode", 0) == 1);
}

void the_last_choice_for_the_same_keys_comes_first() {
    grid_fixture::Session session("grid_memory_recent", grid_fixture::words_c());
    MsimeSession *s = session.s;
    without_frequency_adjustment(s);

    typed(s, "64");
    select(s, "拟");
    CHECK_TEXT(first(s, "64"), "拟");
    typed(s, "64");
    select(s, "逆");
    CHECK_TEXT(first(s, "64"), "逆");
    CHECK_TEXT(first(s, "426"), "好");
}

void a_choice_under_a_lock_is_also_remembered_without_it() {
    grid_fixture::Session session("grid_memory_lock", grid_fixture::words_c());
    MsimeSession *s = session.s;
    without_frequency_adjustment(s);

    typed(s, "64");
    lock(s, "ni");
    select(s, "拟");
    CHECK_TEXT(first(s, "64"), "拟");
    typed(s, "64");
    lock(s, "ni");
    CHECK_TEXT(std::string(msime_candidate_text(s, 0)), "拟");
}

void a_choice_of_part_of_the_keys_is_not_remembered() {
    grid_fixture::Session session("grid_memory_part", grid_fixture::words_c());
    MsimeSession *s = session.s;
    without_frequency_adjustment(s);

    typed(s, "64426");
    select(s, "拟");
    msime_clear(s);
    CHECK_TEXT(first(s, "64426"), "你好");
    CHECK_TEXT(first(s, "64"), "你");
}

void learning_switched_off_remembers_nothing() {
    grid_fixture::Session session("grid_memory_off", grid_fixture::words_c());
    MsimeSession *s = session.s;
    CHECK(msime_set_option_by_key(s, "android.learning", 0) == 1);

    typed(s, "64");
    select(s, "拟");
    CHECK_TEXT(first(s, "64"), "你");
}

void pinning_after_a_choice_puts_the_pinned_word_first() {
    grid_fixture::Session session("grid_memory_pin", grid_fixture::words_c());
    MsimeSession *s = session.s;
    without_frequency_adjustment(s);

    typed(s, "64");
    select(s, "拟");
    typed(s, "64");
    CHECK(msime_pin_candidate(s, "逆") == 1);
    CHECK_TEXT(std::string(msime_candidate_text(s, 0)), "逆");
    CHECK_TEXT(first(s, "64"), "逆");
    typed(s, "64");
    select(s, "拟");
    typed(s, "64");
    CHECK(msime_pin_candidate(s, "你") == 1);
    CHECK_TEXT(first(s, "64"), "你");
}

void a_fixed_place_beats_the_last_choice_and_stays_with_its_reading() {
    grid_fixture::Session session("grid_memory_fixed", grid_fixture::words_c());
    MsimeSession *s = session.s;
    without_frequency_adjustment(s);

    typed(s, "64");
    CHECK(msime_fix_candidate(s, "逆", 1) == 1);
    CHECK_TEXT(first(s, "64"), "逆");
    select(s, "拟");
    CHECK_TEXT(first(s, "64"), "逆");
    CHECK(position(s, "拟") == 1);

    CHECK(msime_fix_candidate(s, "逆", 0) == 1);
    CHECK_TEXT(first(s, "64"), "拟");
    CHECK(msime_fix_candidate(s, "你", 3) == 1);
    typed(s, "64");
    CHECK(position(s, "你") == 2);
}

} // namespace

int main() {
    the_last_choice_for_the_same_keys_comes_first();
    a_choice_under_a_lock_is_also_remembered_without_it();
    a_choice_of_part_of_the_keys_is_not_remembered();
    learning_switched_off_remembers_nothing();
    a_fixed_place_beats_the_last_choice_and_stays_with_its_reading();
    pinning_after_a_choice_puts_the_pinned_word_first();
    return report();
}
