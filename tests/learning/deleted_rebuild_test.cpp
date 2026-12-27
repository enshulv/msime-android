#include "deleted_support.h"

#include <unistd.h>

using namespace deleted_support;
using grid_fixture::typed;

namespace {

void withheld_when_typed_alone(MsimeSession *s, const std::string &keys, const std::string &word) {
    typed(s, keys);
    CHECK(!has_candidate(s, word));
    CHECK(has_sentence(s));
}

void spelled_inside_longer_input(MsimeSession *s, const std::string &keys, const std::string &part) {
    typed(s, keys);
    CHECK(shows(s, part));
}

void a_deleted_user_word_comes_back_only_in_longer_input(MsimeSession *s) {
    CHECK(msime_user_add_word(s, "peng'gou", "朋购") == 1);
    forget(s, "peng'gou", "朋购");
    withheld_when_typed_alone(s, "penggou", "朋购");
    spelled_inside_longer_input(s, "woshipenggou", "朋购");
    CHECK(msime_user_add_word(s, "peng'gou", "朋购") == 1);
    typed(s, "penggou");
    CHECK(has_candidate(s, "朋购"));
    forget(s, "peng'gou", "朋购");
}

void a_longer_word_is_withheld_however_it_is_split(MsimeSession *s) {
    CHECK(msime_user_add_word(s, "zhan'lve'tu", "战略图") == 1);
    forget(s, "zhan'lve'tu", "战略图");
    withheld_when_typed_alone(s, "zhanluetu", "战略图");
}

void a_key_typed_with_u_counts_as_v(MsimeSession *s) {
    CHECK(msime_user_add_word(s, "lue'peng", "略朋") == 1);
    forget(s, "lue'peng", "略朋");
    withheld_when_typed_alone(s, "luepeng", "略朋");
}

void the_nine_key_grid_withholds_it_only_when_typed_alone(MsimeSession *s) {
    msime_set_scheme(s, 2);
    msime_set_grid(s, 0);
    typed(s, "7364468");
    CHECK(!has_candidate(s, "朋购"));
    CHECK(has_sentence(s));
    msime_set_scheme(s, 0);
}

void a_deleted_shipped_word_leaves_longer_words_and_input_alone(MsimeSession *s) {
    forget(s, "de'shi", "的士");
    typed(s, "deshi");
    CHECK(!has_candidate(s, "的士"));
    CHECK(has_sentence(s));
    CHECK(msime_user_add_word(s, "shi'de'shi", "是的士") == 1);
    typed(s, "shideshi");
    CHECK(has_candidate(s, "是的士"));
    typed(s, "woshideshi");
    CHECK(has_sentence(s));
}

void the_search_ends_when_every_combination_is_deleted(MsimeSession *s) {
    CHECK(msime_user_add_word(s, "zhan'tu", "展图") == 1);
    forget(s, "zhan'tu", "展图");
    alarm(60);
    typed(s, "zhantu");
    alarm(0);
    CHECK(!has_candidate(s, "展图"));
    CHECK(!has_sentence(s));
    CHECK(has_candidate(s, "展"));
}

void sentences_keep_the_deleted_words_a_user_types_every_day(MsimeSession *s) {
    forget(s, "wo'shi", "我是");
    forget(s, "shi'de", "是的");
    withheld_when_typed_alone(s, "woshi", "我是");
    withheld_when_typed_alone(s, "shide", "是的");
    spelled_inside_longer_input(s, "woshixuesheng", "我是学生");

    msime_set_scheme(s, 1);
    withheld_when_typed_alone(s, "woui", "我是");
    spelled_inside_longer_input(s, "wouixtug", "我是学生");

    msime_set_scheme(s, 2);
    msime_set_grid(s, 0);
    typed(s, "96744");
    CHECK(!has_candidate(s, "我是"));
    spelled_inside_longer_input(s, "9674498374364", "我是学生");
    msime_set_scheme(s, 0);
}

} // namespace

int main() {
    {
        grid_fixture::Session session("deleted_rebuild", words());
        MsimeSession *s = session.s;
        msime_set_scheme(s, 0);
        a_deleted_user_word_comes_back_only_in_longer_input(s);
        a_longer_word_is_withheld_however_it_is_split(s);
        a_key_typed_with_u_counts_as_v(s);
        the_nine_key_grid_withholds_it_only_when_typed_alone(s);
        a_deleted_shipped_word_leaves_longer_words_and_input_alone(s);
        the_search_ends_when_every_combination_is_deleted(s);
        sentences_keep_the_deleted_words_a_user_types_every_day(s);
    }
    return report();
}
