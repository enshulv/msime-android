#include "support.h"

#include <string>

namespace {

void type(MsimeSession *s, const std::string &input) {
    msime_clear(s);
    type_letters(s, input);
    std::printf("%s -> %s\n", input.c_str(), join_candidates(s, 5).c_str());
}

std::string text_at(MsimeSession *s, int index) {
    return index < msime_candidate_count(s) ? msime_candidate_text(s, index) : "";
}

int completions(MsimeSession *s) {
    int count = 0;
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (std::string(msime_candidate_source(s, i)) == "completion") ++count;
    }
    return count;
}

void one_completion_in_second_place(MsimeSession *s) {
    type(s, "zhonghuarenmin");
    CHECK(completions(s) == 1);
    CHECK(text_at(s, 1) == "中华人民共和国");
    CHECK(msime_candidate_consumed(s, 1) == 14);

    type(s, "chuangqianmingyue");
    CHECK(text_at(s, 1) == "床前明月光");

    type(s, "makesizhu");
    CHECK(text_at(s, 1) == "马克思主义");
}

void a_dictionary_word_takes_its_only_longer_word(MsimeSession *s) {
    type(s, "aganzhengzhuan");
    CHECK(text_at(s, 0) == "阿甘正传");
    CHECK(text_at(s, 1) == "阿甘正传电影");
    CHECK(completions(s) == 1);
}

void many_floor_weight_words_are_not_offered(MsimeSession *s) {
    type(s, "rengongzhineng");
    CHECK(text_at(s, 0) == "人工智能");
    CHECK(completions(s) == 0);
}

void a_word_the_user_chose_is_offered(MsimeSession *s) {
    CHECK(msime_user_add_word(s, "ren'gong'zhi'neng'chan'pin", "人工智能产品") == 1);
    type(s, "rengongzhineng");
    CHECK(text_at(s, 1) == "人工智能产品");
    CHECK(completions(s) == 1);
    msime_user_remove_word(s, "人工智能产品");
}

void a_completion_can_be_deleted(MsimeSession *s) {
    type(s, "aganzhengzhuan");
    CHECK(text_at(s, 1) == "阿甘正传电影");
    CHECK(std::string(msime_candidate_source(s, 1)) == "completion");
    CHECK(msime_delete_candidate(s, "阿甘正传电影") == 1);
    type(s, "aganzhengzhuan");
    CHECK(completions(s) == 0);
    CHECK(!has_candidate(s, "阿甘正传电影"));
}

void the_key_grids_complete_too(MsimeSession *s) {
    msime_set_scheme(s, 2);
    msime_set_grid(s, 1);
    msime_clear(s);
    type_letters(s, "zgobgguaeebmub");
    CHECK(text_at(s, 0) == "中华人民");
    CHECK(text_at(s, 1) == "中华人民共和国");
    msime_set_grid(s, 0);
    msime_set_scheme(s, 0);
}

void short_first_choices_are_left_alone(MsimeSession *s) {
    type(s, "zhongguo");
    CHECK(completions(s) == 0);
    type(s, "woxiangni");
    CHECK(completions(s) == 0);
}

void minimum_length_and_switch(MsimeSession *s) {
    CHECK(msime_set_option_by_key(s, "association.prefix_completion_min_chars", 5) == 1);
    type(s, "zhonghuarenmin");
    CHECK(completions(s) == 0);
    CHECK(msime_set_option_by_key(s, "association.prefix_completion_min_chars", 3) == 1);
    type(s, "woxiangni");
    CHECK(completions(s) <= 1);
    CHECK(msime_set_option_by_key(s, "association.prefix_completion_min_chars", 4) == 1);

    msime_set_option(s, 3, 0);
    type(s, "zhonghuarenmin");
    CHECK(completions(s) == 0);
    msime_set_option(s, 3, 1);
}

void abbreviated_input_is_not_completed(MsimeSession *s) {
    type(s, "zhonghuarenm");
    CHECK(completions(s) == 0);
}

} // namespace

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "completion_rules");
        MsimeSession *s = fixture.s;
        msime_set_option(s, 10, 0);
        one_completion_in_second_place(s);
        a_dictionary_word_takes_its_only_longer_word(s);
        many_floor_weight_words_are_not_offered(s);
        a_word_the_user_chose_is_offered(s);
        a_completion_can_be_deleted(s);
        short_first_choices_are_left_alone(s);
        the_key_grids_complete_too(s);
        minimum_length_and_switch(s);
        abbreviated_input_is_not_completed(s);
    }
    return report();
}
