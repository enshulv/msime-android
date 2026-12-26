#include "grid_fixture.h"

#include "msime/resources/grid.h"

#include <string>

namespace {

const std::string kPhrase = "很高兴认识你";

int position(MsimeSession *s, const std::string &text) {
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (text == msime_candidate_text(s, i)) return i;
    }
    return -1;
}

void enter(MsimeSession *s, int grid, const std::string &keys) {
    msime_clear(s);
    grid_fixture::type(s, grid < 0 ? keys : msime::grid_encode(static_cast<msime::KeyGrid>(grid), keys));
}

std::string word_after(MsimeSession *s, int from) {
    for (int i = from; i < msime_candidate_count(s); ++i) {
        if (kPhrase != msime_candidate_text(s, i)) return msime_candidate_text(s, i);
    }
    return {};
}

void the_phrase_steps_back_behind_chosen_words(int grid) {
    grid_fixture::Session session("grid_phrase_step_" + std::to_string(grid + 1),
                                  {{{"ni'hao", "你好", 1000}, {"ni'hao", "拟好", 800}, {"ni'hao", "逆号", 600}}, {}});
    MsimeSession *s = session.s;
    if (grid < 0) {
        msime_set_scheme(s, 0);
    } else {
        msime_set_grid(s, grid);
    }
    msime_add_quick_phrase(s, "nh", kPhrase.c_str());

    enter(s, grid, "nh");
    CHECK(position(s, kPhrase) == 0);
    msime_select(s, position(s, word_after(s, 0)));

    enter(s, grid, "nh");
    CHECK(position(s, kPhrase) == 1);
    const std::string second = word_after(s, 2);
    msime_select(s, position(s, second));

    enter(s, grid, "nh");
    CHECK(position(s, second) == 0);
    CHECK(position(s, kPhrase) == 2);
    CHECK(msime_set_option_by_key(s, "utility.quick_phrase_frequency", 0) == 1);
    enter(s, grid, "nh");
    CHECK(position(s, kPhrase) <= 1);
    CHECK(msime_set_option_by_key(s, "utility.quick_phrase_frequency", 1) == 1);

    enter(s, grid, "nh");
    msime_select(s, position(s, kPhrase));
    enter(s, grid, "nh");
    CHECK(position(s, kPhrase) <= 1);
}

void english_does_not_count_as_a_step(int grid) {
    grid_fixture::Session session("grid_phrase_english_" + std::to_string(grid),
                                  {{{"wo'men", "我们", 1000}, {"wo'men", "我能", 800}}, {{"women", "women", 900}}});
    MsimeSession *s = session.s;
    msime_set_grid(s, grid);
    msime_add_quick_phrase(s, "women", kPhrase.c_str());

    enter(s, grid, "women");
    CHECK(position(s, "women") >= 0);
    msime_select(s, position(s, "我们"));
    enter(s, grid, "women");
    msime_select(s, position(s, "我能"));

    enter(s, grid, "women");
    CHECK(position(s, "我能") == 0);
    CHECK(position(s, kPhrase) > position(s, "我们"));
}

void dates_do_not_count_as_steps(int grid) {
    grid_fixture::Session session("grid_phrase_dates_" + std::to_string(grid),
                                  {{{"ri'qi", "日期", 1000}, {"ri'qi", "日气", 800}}, {}});
    MsimeSession *s = session.s;
    msime_set_grid(s, grid);
    msime_set_fixed_time(s, 2026, 3, 7, 9, 5, 4, 6);
    msime_add_quick_phrase(s, "riqi", kPhrase.c_str());

    enter(s, grid, "riqi");
    msime_select(s, position(s, "日期"));

    enter(s, grid, "riqi");
    int last_date = -1;
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (std::string(msime_candidate_source(s, i)) == "datetime") last_date = i;
    }
    CHECK(last_date > 0);
    CHECK(position(s, kPhrase) == last_date + 1);
}

void the_recent_word_moves_to_the_front_after_the_phrase_is_placed(int grid) {
    grid_fixture::Session session("grid_phrase_recent_" + std::to_string(grid),
                                  {{{"ni", "你", 1000}, {"ni", "拟", 800}, {"ni", "逆", 600}}, {}});
    MsimeSession *s = session.s;
    msime_set_grid(s, grid);
    msime_add_quick_phrase(s, "ni", kPhrase.c_str());

    enter(s, grid, "ni");
    msime_select(s, position(s, word_after(s, 0)));

    CHECK(msime_set_option_by_key(s, "frequency_adjustment.trigger_count", 10) == 1);
    enter(s, grid, "ni");
    CHECK(position(s, kPhrase) == 1);
    const std::string last = word_after(s, 3);
    msime_select(s, position(s, last));

    enter(s, grid, "ni");
    CHECK(position(s, last) == 0);
    CHECK(position(s, kPhrase) == 2);
}

} // namespace

int main() {
    for (const int grid : {-1, 0, 1, 2}) {
        std::printf("grid %d\n", grid);
        the_phrase_steps_back_behind_chosen_words(grid);
    }
    for (const int grid : {0, 1, 2}) {
        std::printf("grid %d english, dates, recent\n", grid);
        english_does_not_count_as_a_step(grid);
        dates_do_not_count_as_steps(grid);
        the_recent_word_moves_to_the_front_after_the_phrase_is_placed(grid);
    }
    return report();
}
