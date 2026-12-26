#include "mode_support.h"

namespace {

void set(MsimeSession *s, const char *key, int value) {
    CHECK(msime_set_option_by_key(s, key, value) == 1);
}

int index_of(MsimeSession *s, const std::string &text) {
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (text == msime_candidate_text(s, i)) return i;
    }
    return -1;
}

void pick(MsimeSession *s, const std::string &keys, const std::string &text) {
    enter_keys(s, keys);
    const int index = index_of(s, text);
    CHECK(index >= 0);
    if (index >= 0) CHECK(std::string(msime_select(s, index)) == text);
}

std::vector<std::string> mixed_dates(MsimeSession *s) {
    enter_keys(s, "rq");
    std::vector<std::string> out;
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (std::string(msime_candidate_source(s, i)) == "datetime") out.push_back(msime_candidate_text(s, i));
    }
    return out;
}

void a_picked_date_format_moves_forward_in_its_category(MsimeSession *s) {
    set(s, "frequency_adjustment.mode", 1);
    pick(s, "Trq", "2026-12-24");
    CHECK_PREFIX(s, "Trq", "2026-12-24", "2026年12月24日", "2026/12/24");
    const std::vector<std::string> mixed = mixed_dates(s);
    CHECK(!mixed.empty() && mixed.front() == "2026-12-24");
    msime_set_fixed_time(s, 2027, 3, 5, 9, 0, 0, 5);
    CHECK_PREFIX(s, "Trq", "2027-03-05", "2027年3月5日");
    CHECK_PREFIX(s, "Tsj", "09:00", "09:00:00");
    msime_set_fixed_time(s, 2026, 12, 24, 14, 5, 9, 4);
}

void the_five_date_time_keywords_share_one_order(MsimeSession *s) {
    set(s, "frequency_adjustment.mode", 1);
    pick(s, "Trqsj", "2026-12-24T14:05:09");
    CHECK_PREFIX(s, "Tdatetime", "2026-12-24T14:05:09");
}

void a_disabled_frequency_mode_keeps_the_order(MsimeSession *s) {
    set(s, "frequency_adjustment.mode", 0);
    pick(s, "Txq", "Thu");
    CHECK_PREFIX(s, "Txq", "星期四", "Thursday", "Thu");
}

void the_trigger_count_delays_the_move(MsimeSession *s) {
    set(s, "frequency_adjustment.mode", 1);
    set(s, "frequency_adjustment.trigger_count", 2);
    pick(s, "Txq", "Thu");
    CHECK_PREFIX(s, "Txq", "星期四");
    pick(s, "Txq", "Thu");
    CHECK_PREFIX(s, "Txq", "Thu", "星期四");
    set(s, "frequency_adjustment.trigger_count", 1);
}

void a_fixed_format_stays_at_its_place_in_the_full_list_only(MsimeSession *s) {
    set(s, "frequency_adjustment.mode", 1);
    enter_keys(s, "Tsj");
    CHECK(msime_fix_candidate(s, "1405", 2) == 1);
    CHECK_PREFIX(s, "Tsj", "14:05", "1405", "14:05:09");
    enter_keys(s, "Tsj");
    CHECK(msime_fixed_position(s, 1) == 2);
    pick(s, "Tsj", "下午2:05");
    CHECK_PREFIX(s, "Tsj", "下午2:05", "1405", "14:05");
    enter_keys(s, "sj");
    const int first = index_of(s, "下午2:05");
    CHECK(first >= 0);
    CHECK(index_of(s, "1405") < 0);
    enter_keys(s, "Tsj");
    CHECK(msime_fix_candidate(s, "1405", 0) == 1);
    CHECK_PREFIX(s, "Tsj", "下午2:05", "14:05", "14:05:09", "1405");
}

void super_jianpin_learns_and_fixes_its_words(MsimeSession *s) {
    set(s, "frequency_adjustment.mode", 1);
    msime_set_scheme(s, 1);
    enter_keys(s, "Jvg");
    CHECK(msime_candidate_count(s) > 4);
    const std::string third = msime_candidate_text(s, 2);
    pick(s, "Jvg", third);
    CHECK_PREFIX(s, "Jvg", third);
    enter_keys(s, "Jvg");
    const std::string fourth = msime_candidate_text(s, 3);
    CHECK(msime_fix_candidate(s, fourth.c_str(), 2) == 1);
    CHECK_PREFIX(s, "Jvg", third, fourth);
    enter_keys(s, "Jvg");
    CHECK(msime_fixed_position(s, 1) == 2);
    CHECK(msime_delete_candidate(s, third.c_str()) == 1);
    CHECK(!has_candidate(s, third.c_str()));
    msime_set_scheme(s, 0);
}

} // namespace

int main(int argc, char **argv) {
    Fixture fixture(argc, argv, "local_learning");
    MsimeSession *s = fixture.s;
    msime_set_fixed_time(s, 2026, 12, 24, 14, 5, 9, 4);
    set(s, "android.learning", 1);
    a_picked_date_format_moves_forward_in_its_category(s);
    the_five_date_time_keywords_share_one_order(s);
    a_disabled_frequency_mode_keeps_the_order(s);
    the_trigger_count_delays_the_move(s);
    a_fixed_format_stays_at_its_place_in_the_full_list_only(s);
    super_jianpin_learns_and_fixes_its_words(s);
    return report();
}
