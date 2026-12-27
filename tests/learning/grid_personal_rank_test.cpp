#include "grid_fixture.h"

#include "msime/capi/nine_key.h"

using grid_fixture::typed;

namespace {

grid_fixture::Words words_d(int crowd = 0) {
    grid_fixture::Words words{{{"mi", "米", 500},
                               {"ni", "你", 400},
                               {"mi", "密", 300},
                               {"ni'hao", "你好", 1000},
                               {"mei'ge", "每个", 900},
                               {"na'ge", "那个", 800},
                               {"ni'he", "你和", 700},
                               {"nian'huo", "年货", 600}},
                              {}};
    for (int i = 0; i < crowd; ++i) {
        const std::string tens(1, static_cast<char>('a' + i / 26));
        const std::string ones(1, static_cast<char>('a' + i % 26));
        words.pinyin.push_back({"nan'han", "南" + tens + ones, 650});
    }
    return words;
}

const char *const kUnused = "米 | 你 | 密 | 你好 | 每个 | 那个 | 你和 | 年货";

struct Session : grid_fixture::Session {
    explicit Session(const std::string &name, int crowd = 0) : grid_fixture::Session(name, words_d(crowd)) {
        CHECK(msime_set_option_by_key(s, "general.cn_en_mixed_input", 0) == 1);
        CHECK(msime_set_option_by_key(s, "association.sentence_wordlattice", 0) == 1);
    }
};

int position(MsimeSession *s, const std::string &text) {
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (text == msime_candidate_text(s, i)) return i + 1;
    }
    return 0;
}

void pick(MsimeSession *s, const std::string &keys, const std::string &text) {
    msime_clear(s);
    grid_fixture::type(s, keys);
    const int at = position(s, text);
    CHECK(at > 0);
    CHECK_TEXT(std::string(msime_select(s, at - 1)), text);
}

void mode(MsimeSession *s, int value) {
    CHECK(msime_set_option_by_key(s, "frequency_adjustment.mode", value) == 1);
}

constexpr int kDisabled = 0;
constexpr int kPin = 1;
constexpr int kPromote = 4;

void shorter_and_composed_rows_stay_behind_words_for_all_the_keys() {
    grid_fixture::Session session(
        "grid_personal_rows_behind",
        {{{"o", "哦", 400}, {"de", "的", 300}, {"mian'fei'de", "免费的", 900}, {"neng'da'dao", "能达到", 600}}, {}});
    MsimeSession *s = session.s;
    CHECK(msime_set_option_by_key(s, "general.cn_en_mixed_input", 0) == 1);
    CHECK_TEXT(typed(s, "633"), "免费的 | 能达到 | 哦的 | 哦");
    mode(s, kPin);
    pick(s, "633", "能达到");
    CHECK_TEXT(typed(s, "633"), "能达到 | 免费的 | 哦的 | 哦");
}

void each_pick_moves_the_word_forward_until_the_leading_syllables() {
    Session session("grid_personal_promote");
    MsimeSession *s = session.s;
    CHECK_TEXT(typed(s, "64"), kUnused);
    pick(s, "64", "年货");
    typed(s, "64");
    CHECK(position(s, "年货") == 5);
    pick(s, "64", "年货");
    typed(s, "64");
    CHECK(position(s, "年货") == 4);
    pick(s, "64", "年货");
    CHECK_TEXT(typed(s, "64"), "米 | 你 | 密 | 年货 | 你好 | 每个 | 那个 | 你和");
}

void a_cut_lets_the_word_take_the_first_place() {
    Session session("grid_personal_cut");
    MsimeSession *s = session.s;
    mode(s, kPin);
    pick(s, "64", "年货");
    typed(s, "6'4");
    CHECK(position(s, "年货") == 1);
    typed(s, "64");
    CHECK(position(s, "年货") == 4);
}

void pin_takes_one_pick_to_the_furthest_place_the_rules_allow() {
    for (const std::string keys : {"64", "6'4"}) {
        Session session("grid_personal_pin_once");
        MsimeSession *s = session.s;
        mode(s, kPin);
        pick(s, keys, "年货");
        typed(s, "6'4");
        CHECK(position(s, "年货") == 1);
        CHECK_TEXT(typed(s, "64"), "米 | 你 | 密 | 年货 | 你好 | 每个 | 那个 | 你和");
    }
}

void words_aiming_for_one_place_keep_their_order() {
    Session session("grid_personal_tie");
    MsimeSession *s = session.s;
    mode(s, kPin);
    pick(s, "64", "年货");
    pick(s, "64", "每个");
    CHECK_TEXT(typed(s, "6'4").substr(0, std::string("每个 | 年货 | 你好").size()), "每个 | 年货 | 你好");
}

void the_trigger_count_delays_the_move() {
    Session session("grid_personal_trigger");
    MsimeSession *s = session.s;
    CHECK(msime_set_option_by_key(s, "frequency_adjustment.trigger_count", 2) == 1);
    pick(s, "64", "年货");
    CHECK_TEXT(typed(s, "64"), kUnused);
    pick(s, "64", "年货");
    typed(s, "64");
    CHECK(position(s, "年货") == 5);
}

void disabled_adjustment_counts_without_moving() {
    Session session("grid_personal_disabled");
    MsimeSession *s = session.s;
    mode(s, kDisabled);
    pick(s, "64", "年货");
    CHECK_TEXT(typed(s, "64"), kUnused);
    mode(s, kPromote);
    typed(s, "64");
    CHECK(position(s, "年货") == 5);
}

void a_pick_on_the_full_keyboard_counts_too() {
    Session session("grid_personal_quanpin");
    MsimeSession *s = session.s;
    mode(s, kDisabled);
    msime_set_scheme(s, 0);
    pick(s, "nianhuo", "年货");
    msime_set_scheme(s, 2);
    msime_set_grid(s, 0);
    mode(s, kPromote);
    typed(s, "64");
    CHECK(position(s, "年货") == 5);
}

void deleting_the_word_or_the_data_restores_the_order() {
    Session session("grid_personal_clear");
    MsimeSession *s = session.s;
    pick(s, "64", "年货");
    pick(s, "64", "年货");
    CHECK(msime_clear_user_data(s) == 1);
    CHECK_TEXT(typed(s, "64"), kUnused);
    pick(s, "64", "年货");
    typed(s, "64");
    CHECK(msime_delete_candidate(s, "年货") == 1);
    CHECK_TEXT(typed(s, "64"), "米 | 你 | 密 | 你好 | 每个 | 那个 | 你和");
}

void a_fixed_place_is_applied_after_the_count() {
    Session session("grid_personal_fixed");
    MsimeSession *s = session.s;
    pick(s, "64", "年货");
    typed(s, "64");
    CHECK(msime_fix_candidate(s, "年货", 2) == 1);
    typed(s, "64");
    CHECK(position(s, "年货") == 2);
}

void a_used_word_survives_the_initials_limit() {
    Session session("grid_personal_crowd", 70);
    MsimeSession *s = session.s;
    typed(s, "64");
    CHECK(position(s, "年货") == 0);
    mode(s, kDisabled);
    msime_set_scheme(s, 0);
    pick(s, "nianhuo", "年货");
    msime_set_scheme(s, 2);
    msime_set_grid(s, 0);
    typed(s, "64");
    CHECK(position(s, "年货") == msime_candidate_count(s));
    mode(s, kPromote);
    typed(s, "64");
    CHECK(position(s, "年货") == 5);
}

void a_used_word_is_looked_for_among_the_first_512_initials() {
    for (const int crowd : {507, 508}) {
        Session session("grid_personal_reach", crowd);
        MsimeSession *s = session.s;
        mode(s, kDisabled);
        msime_set_scheme(s, 0);
        pick(s, "nianhuo", "年货");
        msime_set_scheme(s, 2);
        msime_set_grid(s, 0);
        mode(s, kPromote);
        typed(s, "64");
        CHECK((position(s, "年货") > 0) == (crowd == 507));
    }
}

} // namespace

int main() {
    a_used_word_is_looked_for_among_the_first_512_initials();
    shorter_and_composed_rows_stay_behind_words_for_all_the_keys();
    each_pick_moves_the_word_forward_until_the_leading_syllables();
    a_cut_lets_the_word_take_the_first_place();
    pin_takes_one_pick_to_the_furthest_place_the_rules_allow();
    words_aiming_for_one_place_keep_their_order();
    the_trigger_count_delays_the_move();
    disabled_adjustment_counts_without_moving();
    a_pick_on_the_full_keyboard_counts_too();
    deleting_the_word_or_the_data_restores_the_order();
    a_fixed_place_is_applied_after_the_count();
    a_used_word_survives_the_initials_limit();
    return report();
}
