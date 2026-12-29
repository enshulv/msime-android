#include "msime/capi/dictionary.h"
#include "msime/capi/english.h"
#include "support.h"

#include <string>

static int count_source(MsimeSession *s, const std::string &source) {
    int found = 0;
    for (int i = 0; i < msime_candidate_count(s); ++i) found += source == msime_candidate_source(s, i);
    return found;
}

static int find(MsimeSession *s, const std::string &text) {
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (text == msime_candidate_text(s, i)) return i;
    }
    return -1;
}

static void enter(MsimeSession *s, const std::string &keys) {
    msime_clear(s);
    type_letters(s, keys);
}

static void option(MsimeSession *s, const char *key, int value) {
    CHECK(msime_set_option_by_key(s, key, value) == 1);
}

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "mixed_sources");
        MsimeSession *s = fixture.s;
        msime_set_fixed_time(s, 2026, 3, 7, 9, 5, 4, 6);
        enter(s, "weixiao");
        CHECK(count_source(s, "emoji") == 1);
        CHECK(count_source(s, "kaomoji") == 0);
        msime_set_option_by_key(s, "general.kaomoji_mixed_input", 1);

        enter(s, "alph");
        CHECK(count_source(s, "english") == 0);
        enter(s, "alpha");
        CHECK(find(s, "alpha") >= 0);
        CHECK(count_source(s, "english") >= 1);
        CHECK(count_source(s, "english") <= 5);
        option(s, "general.cn_en_mixed_input_first_page_count", 3);
        CHECK(count_source(s, "english") >= 2);
        option(s, "general.cn_en_mixed_input_min_chars", 1);
        enter(s, "hel");
        CHECK(count_source(s, "english") >= 1);
        option(s, "general.cn_en_mixed_input_min_chars", 5);

        enter(s, "weixia");
        CHECK(count_source(s, "emoji") == 0);
        enter(s, "weixiao");
        CHECK(has_candidate(s, "😊"));
        CHECK(count_source(s, "emoji") == 1);
        CHECK(find(s, "😊") == 5);
        enter(s, "w");
        CHECK(count_source(s, "emoji") == 0);
        CHECK(count_source(s, "kaomoji") == 0);

        enter(s, "riqi");
        CHECK(count_source(s, "datetime") == 3);
        CHECK(std::string(msime_candidate_source(s, 1)) == "datetime");
        enter(s, "xq");
        CHECK(count_source(s, "datetime") == 3);

        CHECK(find(s, "📅日期") == -1);
        option(s, "utility.date_time_menu", 1);
        enter(s, "riqi");
        CHECK(std::string(msime_candidate_source(s, 1)) == "datetime");
        CHECK(find(s, "📅日期") == 2);
        enter(s, "shijian");
        CHECK(find(s, "🕒时间") == 2);
        option(s, "utility.date_time_menu", 0);

        msime_add_quick_phrase(s, "yx", "邮箱地址");
        msime_add_quick_phrase(s, "yxx", "另一条");
        enter(s, "yx");
        CHECK(find(s, "邮箱地址") == 0);
        CHECK(find(s, "另一条") == -1);
        enter(s, "y");
        CHECK(find(s, "邮箱地址") == -1);

        option(s, "utility.mixed_candidates", 0);
        for (const char *keys : {"alpha", "weixiao", "riqi", "yx"}) {
            enter(s, keys);
            for (const char *source : {"english", "emoji", "kaomoji", "datetime", "phrase"})
                CHECK(count_source(s, source) == 0);
        }
        option(s, "utility.mixed_candidates", 1);

        enter(s, "nihaoweixiao");
        const int partial = find(s, "你好");
        CHECK(partial >= 0);
        msime_select(s, partial);
        CHECK(std::string(msime_raw(s)) == "weixiao");
        CHECK(count_source(s, "emoji") == 0);
        enter(s, "weixiao");
        CHECK(count_source(s, "emoji") > 0);

        enter(s, "xl");
        CHECK(count_source(s, "symbol") >= 1);
        CHECK(count_source(s, "symbol") <= 3);
        CHECK(find(s, "α") >= 0);
        enter(s, "x");
        CHECK(count_source(s, "symbol") == 0);
        enter(s, "alpha");
        CHECK(find(s, "α") >= 0);
        enter(s, "alph");
        CHECK(count_source(s, "symbol") == 0);
        option(s, "general.symbol_mixed_input", 0);
        enter(s, "alpha");
        CHECK(count_source(s, "symbol") == 0);
        option(s, "general.symbol_mixed_input", 1);
        option(s, "utility.mixed_candidates", 0);
        enter(s, "alpha");
        CHECK(count_source(s, "symbol") == 0);
        option(s, "utility.mixed_candidates", 1);

        enter(s, "Zqxvw");
        CHECK(std::string(msime_enter(s)) == "Zqxvw");
        enter(s, "zqxvw");
        CHECK(find(s, "Zqxvw") >= 0);
        enter(s, "zqxv");
        CHECK(find(s, "Zqxvw") == -1);

        enter(s, "NiDa");
        CHECK(std::string(msime_candidate_text(s, 0)) == "NiDa");
        CHECK(std::string(msime_candidate_source(s, 0)) == "raw");
        CHECK(std::string(msime_candidate_source(s, 1)) != "raw");
        const int learned = msime_user_word_count(s);
        CHECK(std::string(msime_select(s, 0)) == "NiDa");
        CHECK(msime_composing(s) == 0);
        CHECK(msime_user_word_count(s) == learned);
        enter(s, "nida");
        CHECK(count_source(s, "raw") == 0);
        enter(s, "Ni'hao");
        CHECK(count_source(s, "raw") == 0);
        msime_set_scheme(s, 1);
        enter(s, "Nihc");
        CHECK(std::string(msime_candidate_text(s, 0)) == "Nihc");
        msime_set_scheme(s, 0);

        msime_set_scheme(s, 1);
        enter(s, "uijm");
        CHECK(count_source(s, "datetime") == 3);
        enter(s, "wwxn");
        CHECK(has_candidate(s, "😊"));
        enter(s, "rq");
        CHECK(count_source(s, "datetime") == 3);
        enter(s, "yx");
        CHECK(find(s, "邮箱地址") == 0);
        msime_set_scheme(s, 0);
        msime_set_scheme(s, 0);
        msime_set_mode(s, 0);
        option(s, "general.emoji_mixed_input", 0);
        msime_add_quick_phrase(s, "dz1", "一号地址");
        msime_add_quick_phrase(s, "dz2", "二号地址");
        enter(s, "d");
        CHECK(find(s, "一号地址") == -1);
        enter(s, "dz");
        CHECK(find(s, "一号地址") == 5);
        CHECK(find(s, "二号地址") == 6);
        CHECK(msime_input_digit(s, '3') == 0);
        CHECK(std::string(msime_raw(s)) == "dz");
        CHECK(msime_input_digit(s, '2') == 1);
        CHECK(std::string(msime_raw(s)) == "dz2");
        CHECK(find(s, "二号地址") == 0);
        CHECK(find(s, "一号地址") == -1);
        msime_clear(s);
        CHECK(msime_input_digit(s, '1') == 0);

        for (const char *key : {"utility.quick_phrase_candidates", "utility.mixed_candidates"}) {
            option(s, key, 0);
            enter(s, "dz");
            CHECK(msime_input_digit(s, '1') == 0);
            option(s, key, 1);
        }
        msime_set_scheme(s, 3);
        enter(s, "dz");
        CHECK(msime_input_digit(s, '1') == 0);
        msime_set_scheme(s, 0);

        msime_add_quick_phrase(s, "nihao1", "你好");
        enter(s, "nihao");
        CHECK(find(s, "你好") == 0);

        enter(s, "nidz");
        msime_add_quick_phrase(s, "hao1", "三号地址");
        enter(s, "nihao");
        const int word = find(s, "你");
        CHECK(word >= 0);
        msime_select(s, word);
        CHECK(std::string(msime_raw(s)) == "hao");
        CHECK(msime_input_digit(s, '1') == 0);
        CHECK(std::string(msime_raw(s)) == "hao");

        msime_set_mode(s, 2);
        enter(s, "dz");
        CHECK(msime_input_digit(s, '1') == 0);
        msime_clear(s);
        msime_set_mode(s, 0);

        msime_add_quick_phrase(s, "rqx1", "别的");
        msime_set_option_by_key(s, "general.emoji_mixed_input", 0);
        enter(s, "date");
        CHECK(std::string(msime_candidate_source(s, 0)) == "datetime");
        enter(s, "time");
        CHECK(std::string(msime_candidate_source(s, 0)) == "datetime");

        enter(s, "date");
        int at = 0;
        while (at < msime_candidate_count(s) && std::string(msime_candidate_source(s, at)) == "datetime") ++at;
        const std::string pinned = msime_candidate_text(s, at);
        CHECK(msime_fix_candidate(s, pinned.c_str(), 1) == 1);
        enter(s, "date");
        CHECK(pinned == msime_candidate_text(s, 0));
        CHECK(std::string(msime_candidate_source(s, 1)) == "datetime");

        for (int i = 10; i < 32; ++i) {
            const std::string number = std::to_string(i);
            msime_add_quick_phrase(s, ("dz" + number).c_str(), ("长码地址" + number).c_str());
        }
        msime_add_quick_phrase(s, "dz", "整串地址");
        enter(s, "dz");
        CHECK(find(s, "整串地址") == 0);
        CHECK(count_source(s, "phrase") == 20);
        CHECK(msime_phrase_save(s, nullptr, nullptr, "dz", "常用地址", 1000) == 0);
        enter(s, "dz");
        CHECK(find(s, "常用地址") == 0);
        CHECK(find(s, "整串地址") == 1);
    }
    {
        Fixture fixture(argc, argv, "mixed_sources_published");
        MsimeSession *s = fixture.s;
        const auto find_word = [s](const std::string &word) {
            for (int i = 0; i < msime_candidate_count(s); ++i) {
                std::string text = msime_candidate_text(s, i);
                for (char &ch : text) ch = ch >= 'A' && ch <= 'Z' ? static_cast<char>(ch - 'A' + 'a') : ch;
                if (text == word) return i;
            }
            return -1;
        };
        msime_set_fixed_time(s, 2026, 3, 7, 9, 5, 4, 6);
        for (const char *word : {"good", "wifi", "home", "work", "app"}) {
            enter(s, word);
            CHECK(find_word(word) >= 0);
        }
        enter(s, "wifi");
        CHECK(find_word("wifi") == 0);
        CHECK(std::string(msime_select(s, 0)) == "WiFi");
        option(s, "general.emoji_mixed_input", 0);
        enter(s, "shi");
        for (int i = 0; i < 6; ++i) CHECK(std::string(msime_candidate_source(s, i)) != "emoji");
        enter(s, "nihao");
        CHECK(count_source(s, "emoji") == 0);
        option(s, "general.emoji_mixed_input", 1);
        enter(s, "nihao");
        CHECK(has_candidate(s, "👋"));
        for (const char *syllable : {"shi", "wo", "xie"}) {
            enter(s, syllable);
            CHECK(count_source(s, "emoji") == 0);
        }
        option(s, "general.emoji_mixed_input", 0);

        for (const char *word : {"tong", "fang", "time", "like", "game"}) {
            enter(s, word);
            CHECK(find_word(word) == 5);
        }
        enter(s, "women");
        CHECK(find_word("women") == 1);
        const auto english_on_first_page = [s] {
            int found = 0;
            for (int i = 0; i < 6; ++i)
                if (std::string(msime_candidate_source(s, i)) == "english") ++found;
            return found;
        };
        CHECK(english_on_first_page() == 1);
        option(s, "general.cn_en_mixed_input_first_page_count", 3);
        enter(s, "women");
        CHECK(english_on_first_page() == 2);
        option(s, "general.emoji_mixed_input", 1);
        enter(s, "like");
        CHECK(find_word("like") == 4);
        CHECK(std::string(msime_candidate_source(s, 5)) == "emoji");

        enter(s, "like");
        CHECK(msime_pin_candidate(s, msime_candidate_text(s, find_word("like"))) == 1);
        enter(s, "like");
        CHECK(find_word("like") == 1);
        enter(s, "women");
        CHECK(msime_pin_candidate(s, msime_candidate_text(s, find_word("women"))) == 1);
        enter(s, "wome");
        CHECK(find_word("women") >= 0);

        msime_set_scheme(s, 1);
        enter(s, "wonde");
        CHECK(find_word("wonderful") == 3);
        option(s, "general.cn_en_mixed_input_min_chars", 4);
        enter(s, "wome");
        CHECK(find_word("women") == 4);
        msime_set_scheme(s, 0);

        option(s, "general.cn_en_mixed_input_min_chars", 5);
        enter(s, "women");
        CHECK(msime_delete_candidate(s, msime_candidate_text(s, find_word("women"))) == 1);
        enter(s, "women");
        CHECK(find_word("women") == -1);

        option(s, "general.cn_en_mixed_input_min_chars", 4);
        msime_clear(s);
        msime_set_scheme(s, 2);
        type_digits(s, "4663");
        CHECK(count_source(s, "english") > 0);
        option(s, "utility.mixed_candidates", 0);
        msime_clear(s);
        type_digits(s, "4663");
        CHECK(msime_candidate_count(s) > 0);
        CHECK(count_source(s, "english") == 0);
    }
    {
        Fixture fixture(argc, argv, "mixed_sources_positions");
        MsimeSession *s = fixture.s;
        option(s, "general.emoji_mixed_input", 0);
        enter(s, "like");
        const int held = find(s, "like");
        CHECK(held == 5);
        msime_select(s, held);
        enter(s, "like");
        CHECK(find(s, "like") == 4);
        for (int i = 0; i < 2; ++i) {
            msime_select(s, find(s, "like"));
            enter(s, "like");
        }
        CHECK(find(s, "like") == 2);
        CHECK(msime_pin_candidate(s, "like") == 1);
        enter(s, "like");
        CHECK(find(s, "like") == 1);
    }
    {
        Fixture fixture(argc, argv, "mixed_sources_pinned_head");
        MsimeSession *s = fixture.s;
        option(s, "frequency_adjustment.mode", 1);
        enter(s, "women");
        CHECK(msime_fix_candidate(s, msime_candidate_text(s, 0), 1) == 1);
        const std::string head = msime_candidate_text(s, 0);
        msime_select(s, find(s, "women"));
        enter(s, "women");
        CHECK(std::string(msime_candidate_text(s, 0)) == head);
    }
    {
        Fixture fixture(argc, argv, "mixed_sources_typed");
        MsimeSession *s = fixture.s;
        for (const char *word : {"Zhangsan", "Lisimou"}) {
            msime_set_mode(s, 1);
            enter(s, word);
            CHECK(std::string(msime_enter(s)) == word);
        }
        msime_set_mode(s, 0);
        enter(s, "zhang");
        CHECK(find(s, "Zhangsan") >= 0);
        CHECK(msime_delete_candidate(s, "Zhangsan") == 1);
        enter(s, "zhangs");
        CHECK(find(s, "Zhangsan") == -1);
        enter(s, "lisim");
        CHECK(find(s, "Lisimou") >= 0);
        const int words = msime_user_word_count(s);
        CHECK(msime_pin_candidate(s, "Lisimou") == 1);
        CHECK(msime_user_word_count(s) == words);
        enter(s, "lisimo");
        CHECK(msime_delete_candidate(s, "Lisimou") == 1);
        enter(s, "lisimou");
        CHECK(find(s, "Lisimou") == -1);
    }
    return report();
}
