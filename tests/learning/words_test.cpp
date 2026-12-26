#include "support.h"

#include <filesystem>

namespace {

int index_of(MsimeSession *s, const std::string &text) {
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (text == msime_candidate_text(s, i)) return i;
    }
    return -1;
}

void input(MsimeSession *s, const std::string &keys) {
    msime_clear(s);
    type_letters(s, keys);
}

void pick(MsimeSession *s, const std::string &text) {
    const int index = index_of(s, text);
    CHECK(index >= 0);
    if (index >= 0) msime_select(s, index);
}

void at(MsimeSession *s, int month, int day) {
    msime_set_fixed_time(s, 2026, month, day, 12, 0, 0, 0);
}

void use_fresh_data(MsimeSession *s, const std::string &directory) {
    std::filesystem::remove_all(directory);
    CHECK(msime_set_user_data(s, directory.c_str()) == 1);
}

void pieces_chosen_one_by_one_become_a_word(int argc, char **argv) {
    Fixture fixture(argc, argv, "words_pieces");
    MsimeSession *s = fixture.s;
    input(s, "shuishan");
    CHECK(msime_user_word_count(s) == 0);
    pick(s, "水");
    pick(s, "扇");
    CHECK(msime_user_word_count(s) == 1);
    CHECK(std::string(msime_user_word_key(s, 0)) == "shui'shan");
    CHECK(std::string(msime_user_word_text(s, 0)) == "水扇");
    CHECK(msime_user_word_weight(s, 0) == 10000);
    input(s, "shuishan");
    CHECK(std::string(msime_candidate_text(s, 0)) == "水扇");
}

void abandoned_pieces_record_nothing(int argc, char **argv) {
    Fixture fixture(argc, argv, "words_abandoned");
    MsimeSession *s = fixture.s;
    input(s, "shuishan");
    pick(s, "水");
    while (msime_composing(s)) msime_backspace(s);
    type_letters(s, "shan");
    pick(s, "扇");
    CHECK(msime_user_word_count(s) == 0);
    input(s, "shuishan");
    pick(s, "水");
    input(s, "shan");
    pick(s, "扇");
    CHECK(msime_user_word_count(s) == 0);
}

void a_sentence_chosen_twice_within_thirty_days_is_kept(int argc, char **argv) {
    Fixture fixture(argc, argv, "words_sentence");
    MsimeSession *s = fixture.s;
    at(s, 3, 1);
    input(s, "nihaoshijie");
    CHECK(std::string(msime_candidate_source(s, 0)) == "sentence");
    pick(s, "你好世界");
    CHECK(msime_user_word_count(s) == 0);
    at(s, 3, 31);
    input(s, "nihaoshijie");
    pick(s, "你好世界");
    CHECK(msime_user_word_count(s) == 1);
    CHECK(msime_user_word_weight(s, 0) == 10000);

    use_fresh_data(s, "words_sentence_late");
    at(s, 3, 1);
    input(s, "nihaoshijie");
    pick(s, "你好世界");
    at(s, 4, 1);
    input(s, "nihaoshijie");
    CHECK(std::string(msime_candidate_source(s, 0)) == "sentence");
    pick(s, "你好世界");
    CHECK(msime_user_word_count(s) == 0);
}

void learning_off_makes_no_words(int argc, char **argv) {
    Fixture fixture(argc, argv, "words_off");
    MsimeSession *s = fixture.s;
    msime_set_option(s, 10, 0);
    input(s, "shuishan");
    pick(s, "水");
    pick(s, "扇");
    CHECK(msime_user_word_count(s) == 0);
}

void a_fixed_word_keeps_its_place(int argc, char **argv) {
    Fixture fixture(argc, argv, "words_fixed");
    MsimeSession *s = fixture.s;
    input(s, "gongshi");
    const int gong = index_of(s, "工时");
    CHECK(msime_candidate_actions(s, gong) == 7);
    CHECK(msime_fix_candidate(s, "工时", 6) == 0);
    CHECK(msime_fix_candidate(s, "工时", 2) == 1);
    input(s, "gongshi");
    CHECK(msime_fixed_position(s, index_of(s, "工时")) == 2);
    CHECK(index_of(s, "工时") == 1);
    CHECK(msime_candidate_actions(s, index_of(s, "工时")) == 6);
    CHECK(msime_pin_candidate(s, "工时") == 0);
    CHECK(msime_fix_candidate(s, "公示", 2) == 1);
    CHECK(msime_fixed_position(s, index_of(s, "工时")) == 0);
    CHECK(msime_fixed_position(s, index_of(s, "公示")) == 2);
    input(s, "gongshi");
    CHECK(index_of(s, "公示") == 1);
    CHECK(msime_fix_candidate(s, "公示", 0) == 1);
    CHECK(msime_fixed_position(s, index_of(s, "公示")) == 0);
    CHECK(msime_fix_candidate(s, "公示", 0) == 0);
}

void the_menu_offers_only_what_would_do_something(int argc, char **argv) {
    Fixture fixture(argc, argv, "words_menu");
    MsimeSession *s = fixture.s;
    input(s, "nihaoshijie");
    CHECK(msime_candidate_actions(s, 0) == 0);
    input(s, "shi");
    CHECK(msime_candidate_actions(s, index_of(s, "是")) == 3);
    pick(s, "时");
    input(s, "shi");
    CHECK(msime_candidate_actions(s, index_of(s, "时")) == 11);
}

} // namespace

int main(int argc, char **argv) {
    pieces_chosen_one_by_one_become_a_word(argc, argv);
    abandoned_pieces_record_nothing(argc, argv);
    a_sentence_chosen_twice_within_thirty_days_is_kept(argc, argv);
    learning_off_makes_no_words(argc, argv);
    a_fixed_word_keeps_its_place(argc, argv);
    the_menu_offers_only_what_would_do_something(argc, argv);
    return report();
}
