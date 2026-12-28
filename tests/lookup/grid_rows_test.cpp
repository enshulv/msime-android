#include "grid_fixture.h"

#include <algorithm>

using grid_fixture::list;
using grid_fixture::type;
using grid_fixture::typed;

static std::string preedit(MsimeSession *s) {
    return msime_preedit(s);
}

static void split_and_rank() {
    grid_fixture::Session session("grid_rows_a", grid_fixture::words_a());
    MsimeSession *s = session.s;
    CHECK(msime_set_option_by_key(s, "general.cn_en_mixed_input_min_chars", 2) == 1);

    CHECK_TEXT(typed(s, "64426"), "你好 | 米好 | 你 | 米 | ogham");
    CHECK_TEXT(std::string(msime_candidate_source(s, 1)), "sentence");
    CHECK_TEXT(preedit(s), "ni'hao");
    CHECK_TEXT(typed(s, "64"), "你 | 米 | 你好 | ogham");
    CHECK_TEXT(preedit(s), "ni");

    typed(s, "64426");
    CHECK_TEXT(std::string(msime_select(s, 2)), "");
    CHECK_TEXT(std::string(msime_picked_text(s)), "你");
    CHECK_TEXT(std::string(msime_raw(s)), "426");
    CHECK_TEXT(list(s, 1), "好");

    msime_set_option(s, 2, 0);
    CHECK_TEXT(typed(s, "64426"), "你好 | 你 | 米 | ogham");
    msime_set_option(s, 2, 1);

    CHECK_TEXT(typed(s, "64'426"), "你好 | 米好 | 你 | 米 | ogham");
    CHECK_TEXT(preedit(s), "ni'hao");
    CHECK(msime_input_letter(s, '\'') == 1);
    CHECK(msime_input_letter(s, '\'') == 0);
    CHECK_TEXT(std::string(msime_raw(s)), "64'426'");
    typed(s, "64'426");
    CHECK_TEXT(std::string(msime_select(s, 2)), "");
    CHECK_TEXT(std::string(msime_picked_text(s)), "你");
    CHECK_TEXT(std::string(msime_raw(s)), "426");

    msime_clear(s);
    CHECK(msime_input_letter(s, '\'') == 0);
    CHECK(msime_input_digit(s, '1') == 0);
    CHECK(msime_input_letter(s, 'n') == 0);
    CHECK(msime_composing(s) == 0);
}

static void english_words_take_their_seats() {
    grid_fixture::Words words = grid_fixture::words_a();
    words.pinyin.push_back({"mi", "迷", 40});
    grid_fixture::Session session("grid_rows_english", words);
    MsimeSession *s = session.s;

    CHECK_TEXT(typed(s, "65"), "ok | old | older");
    CHECK_TEXT(typed(s, "64"), "你 | 米 | 迷 | 你好");
    CHECK_TEXT(typed(s, "653"), "old | older");

    words.english.push_back({"ni", "ni", 10});
    words.english.push_back({"mi", "mi", 5});
    grid_fixture::Session seated("grid_rows_seats", words);
    s = seated.s;
    CHECK_TEXT(typed(s, "64"), "你 | 米 | 迷 | 你好");
    CHECK(msime_set_option_by_key(s, "general.cn_en_mixed_input_min_chars", 2) == 1);
    CHECK_TEXT(typed(s, "64"), "你 | ni | 米 | 迷 | 你好 | mi | ogham");
    CHECK(msime_set_option_by_key(s, "general.cn_en_mixed_input_first_page_count", 2) == 1);
    CHECK_TEXT(typed(s, "64"), "你 | ni | mi | 米 | 迷 | 你好 | ogham");
    msime_set_option_by_key(s, "android.nine_key_english", 0);
    CHECK_TEXT(typed(s, "64"), "你 | 米 | 迷 | 你好");
}

static void cuts_choose_the_reading() {
    grid_fixture::Words words;
    words.pinyin = {{"zi'cong", "自从", 5000}, {"xi'an", "西安", 100}};
    grid_fixture::Session session("grid_rows_cuts", words);
    MsimeSession *s = session.s;

    CHECK_TEXT(typed(s, "9426"), "自从 | 西安");
    CHECK_TEXT(typed(s, "94'26"), "西安 | 自从");
}

static void first_page_favours_spelled_words() {
    grid_fixture::Words words;
    words.pinyin = {{"ai'ge", "挨个", 1000}, {"chi'fan", "吃饭", 6000}};
    {
        grid_fixture::Session session("grid_rows_page", words);
        CHECK_TEXT(typed(session.s, "2443"), "挨个 | 吃饭");
    }
    words.pinyin[1].weight = 6001;
    {
        grid_fixture::Session session("grid_rows_page_heavier", words);
        CHECK_TEXT(typed(session.s, "2443"), "吃饭 | 挨个");
    }
    words.pinyin = {{"de", "的", 100}, {"e", "额", 99}};
    {
        grid_fixture::Session session("grid_rows_page_single", words);
        CHECK_TEXT(typed(session.s, "3"), "的 | 额");
    }
}

static void wrong_key_keeps_the_spelled_prefix() {
    grid_fixture::Session session("grid_rows_wrong", grid_fixture::words_a());
    MsimeSession *s = session.s;

    CHECK(typed(s, "6442677").rfind("你好", 0) == 0);
    CHECK_TEXT(std::string(msime_select(s, 0)), "");
    CHECK_TEXT(std::string(msime_picked_text(s)), "你好");
    CHECK_TEXT(std::string(msime_raw(s)), "77");
}

static void reading_line_spells_stray_keys() {
    grid_fixture::Words words;
    words.pinyin = {{"yi'chan", "遗产", 1000}, {"shi", "是", 100000}, {"gen", "根", 100000}, {"hou", "后", 5000}};
    grid_fixture::Session session("grid_rows_line", words);
    MsimeSession *s = session.s;

    typed(s, "942");
    CHECK_TEXT(preedit(s), "yi'c");
    typed(s, "777");
    CHECK_TEXT(preedit(s), "s's's");
    typed(s, "4468");
    CHECK_TEXT(preedit(s), "g'hou");
    typed(s, "8426");
    CHECK_TEXT(preedit(s), "tian");
}

static void reading_line_keeps_the_keys_after_a_wrong_one() {
    grid_fixture::Session session("grid_rows_stray", grid_fixture::words_a());
    MsimeSession *s = session.s;

    for (const std::string keys : {"6442677", "43556", "77"}) {
        typed(s, keys);
        const std::string line = preedit(s);
        CHECK(std::count_if(line.begin(), line.end(), [](char ch) { return ch != '\''; }) ==
              static_cast<std::ptrdiff_t>(keys.size()));
        CHECK(line.find_first_of("23456789") == std::string::npos);
    }
    typed(s, "6442677");
    CHECK(preedit(s).rfind("ni'hao'", 0) == 0);
    CHECK_TEXT(std::string(msime_candidate_text(s, 0)), "你好");
}

static void a_long_word_is_completed_in_second_place() {
    grid_fixture::Words words;
    words.pinyin = {{"zhong", "中", 100},
                    {"zhong", "种", 90},
                    {"zhong'hua'ren'min", "中华人民", 1000},
                    {"zhong'hua'ren'min'gong'he'guo", "中华人民共和国", 5000}};
    grid_fixture::Session session("grid_rows_completion", words);
    MsimeSession *s = session.s;

    CHECK_TEXT(typed(s, "94664482736646"), "中华人民 | 中华人民共和国 | 中 | 种");
    CHECK_TEXT(std::string(msime_candidate_source(s, 1)), "completion");
}

static void initials_interleave_after_three_words() {
    grid_fixture::Words words;
    words.pinyin = {{"ou", "欧", 900}, {"mu", "木", 800}, {"nu", "女", 700}, {"o", "哦", 1}, {"mei'tian", "每天", 850}};
    grid_fixture::Session session("grid_rows_initials", words);
    MsimeSession *s = session.s;

    CHECK_TEXT(typed(s, "68"), "欧 | 木 | 女 | 每天 | 哦");
    CHECK_TEXT(std::string(msime_candidate_source(s, 3)), "jianpin");
    CHECK_TEXT(typed(s, "6'8"), "每天 | 哦");
    CHECK_TEXT(preedit(s), "m't");
}

static void precise_letters_narrow_one_key() {
    grid_fixture::Words words;
    words.pinyin = {{"ni", "你", 100}, {"mi", "米", 50}, {"li", "里", 80}, {"bi", "比", 60}};
    grid_fixture::Session session("grid_rows_precise", words);
    MsimeSession *s = session.s;

    CHECK_TEXT(typed(s, "NI"), "你");
    CHECK_TEXT(preedit(s), "ni");
    msime_backspace(s);
    type(s, "4");
    CHECK_TEXT(list(s), "你");

    msime_set_grid(s, 1);
    msime_set_fuzzy(s, 1u << 3);
    msime_clear(s);
    type(s, "Nu");
    CHECK_TEXT(list(s), "你 | 里");
}

static void full_composition_commits_the_first_word() {
    grid_fixture::Session session("grid_rows_full", grid_fixture::words_a());
    MsimeSession *s = session.s;

    msime_set_option(s, 2, 0);
    for (int i = 0; i < 24; ++i) type(s, "64");
    CHECK(std::string(msime_raw(s)).size() == 48);
    CHECK(msime_input_digit(s, '6') == 1);
    CHECK_TEXT(std::string(msime_key_commit(s)), "你");
    CHECK(std::string(msime_raw(s)).size() == 47);

    msime_clear(s);
    for (int i = 0; i < 48; ++i) type(s, "7");
    CHECK(msime_input_digit(s, '7') == 0);
    CHECK(std::string(msime_raw(s)).size() == 48);
}

static void only_the_leading_readings_are_looked_up() {
    grid_fixture::Words words;
    words.pinyin = {{"qi'qi'si", "廿四", 100}, {"qi'ri'pi", "廿五", 100}};
    grid_fixture::Session session("grid_rows_readings", words);
    MsimeSession *s = session.s;

    typed(s, "747474");
    CHECK(has_candidate(s, "廿四"));
    CHECK(!has_candidate(s, "廿五"));
}

static void the_list_stops_at_one_hundred_and_twenty_eight() {
    for (const int size : {127, 129}) {
        grid_fixture::Words words;
        const char *const readings[] = {"mi'mi'mi", "mi'mi'ni", "mi'ni'mi", "mi'ni'ni",
                                        "ni'mi'mi", "ni'mi'ni", "ni'ni'mi", "ni'ni'ni"};
        for (int i = 0; i < size; ++i) {
            const std::string tail{static_cast<char>('a' + i / 26), static_cast<char>('a' + i % 26)};
            words.pinyin.push_back({readings[i % 8], "词" + tail, 100});
        }
        grid_fixture::Session session("grid_rows_long_list", words);
        MsimeSession *s = session.s;
        msime_set_option_by_key(s, "association.sentence_wordlattice", 0);
        typed(s, "646464");
        CHECK(msime_candidate_count(s) == (size < 128 ? size : 128));
    }
}

static void initials_are_tried_up_to_five_wide_keys() {
    grid_fixture::Words words;
    words.pinyin = {{"pa'pa'pa'pa'pa", "五个怕", 100}, {"pa'pa'pa'pa'pa'pa", "六个怕", 100}};
    grid_fixture::Session session("grid_rows_codes", words);
    MsimeSession *s = session.s;

    typed(s, "77777");
    CHECK(has_candidate(s, "五个怕"));
    typed(s, "777777");
    CHECK(!has_candidate(s, "六个怕"));
}

int main() {
    only_the_leading_readings_are_looked_up();
    the_list_stops_at_one_hundred_and_twenty_eight();
    initials_are_tried_up_to_five_wide_keys();
    split_and_rank();
    english_words_take_their_seats();
    cuts_choose_the_reading();
    first_page_favours_spelled_words();
    wrong_key_keeps_the_spelled_prefix();
    reading_line_spells_stray_keys();
    reading_line_keeps_the_keys_after_a_wrong_one();
    initials_interleave_after_three_words();
    a_long_word_is_completed_in_second_place();
    precise_letters_narrow_one_key();
    full_composition_commits_the_first_word();
    return report();
}
