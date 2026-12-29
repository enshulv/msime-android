#include "language_support.h"
#include "msime/capi/language_model.h"
#include "support.h"

#include <string>

namespace {

std::string top(MsimeSession *s) {
    return msime_candidate_count(s) > 0 ? msime_candidate_text(s, 0) : "";
}

std::string typed(MsimeSession *s, const std::string &keys, const std::string &meant = {}) {
    msime_clear(s);
    for (size_t i = 0; i < keys.size(); ++i) {
        if (meant.size() == keys.size() && meant[i] != keys[i]) msime_land_next_letter(s, meant[i], 60);
        msime_input_letter(s, keys[i]);
    }
    return top(s);
}

bool among_first_three(MsimeSession *s, const std::string &text) {
    for (int i = 0; i < 3 && i < msime_candidate_count(s); ++i) {
        if (text == msime_candidate_text(s, i)) return true;
    }
    return false;
}

struct Slipped {
    const char *keys;
    const char *meant;
    const char *text;
    const char *preedit;
};

constexpr Slipped kSlipped[] = {
    {"tinhduodr", "tingduode", "挺多的", "ting duo de"},
    {"zhrnhtidhang", "zhengtishang", "整体上", "zheng ti shang"},
};

constexpr Slipped kLetterLost[] = {
    {"lushngyoudianduche", "", "路上有点堵车", "lu shang you dian du che"},
    {"shiqingyijngchulihaole", "", "事情已经处理好了", "shi qing yi jing chu li hao le"},
};

void keys_beside_the_meant_ones_still_read_as_the_sentence(MsimeSession *s, bool modelled) {
    for (const Slipped &one : kSlipped) {
        for (const std::string &meant : {std::string(), std::string(one.meant)}) {
            const std::string first = typed(s, one.keys, meant);
            CHECK(std::string(msime_preedit(s)) == one.preedit);
            CHECK(std::string(msime_raw(s)) == one.keys);
            CHECK(among_first_three(s, one.text));
            if (modelled) CHECK(first == one.text);
            CHECK(msime_candidate_consumed(s, 0) == static_cast<int>(std::string(one.keys).size()));
        }
    }
}

void one_lost_letter_is_put_back(MsimeSession *s) {
    for (const Slipped &one : kLetterLost) {
        CHECK(typed(s, one.keys) == one.text);
        CHECK(std::string(msime_preedit(s)) == one.preedit);
        CHECK(std::string(msime_raw(s)) == one.keys);
    }
}

void initials_typed_on_purpose_keep_their_reading(MsimeSession *s) {
    CHECK(typed(s, "zhegbanben") == "这个版本");
    CHECK(typed(s, "knideba") == "看你的吧");
    CHECK(typed(s, "xbushuole") == "先不说了");
    CHECK(typed(s, "nirzhend") == "你认真的");
    CHECK(typed(s, "jintiandehuiyigaidaoxwule") == "今天的会议改到下午了");
}

void backspace_and_retyping_follow_the_keys(MsimeSession *s) {
    const std::string keys = "zhrnhtidhang";
    typed(s, keys.substr(0, keys.size() - 1));
    const std::string shorter = top(s);
    typed(s, keys);
    CHECK(msime_backspace(s) == 1);
    CHECK(top(s) == shorter);
    msime_input_letter(s, 'g');
    CHECK(top(s) == "整体上");
}

void the_keys_can_still_go_up_as_typed(MsimeSession *s) {
    const std::string keys = "zhrnhtidhang";
    typed(s, keys);
    CHECK(std::string(msime_commit_raw(s)) == keys);
}

void abbreviations_and_unfinished_input_are_left_alone(MsimeSession *s) {
    CHECK(typed(s, "zgr") == "中国人");
    CHECK(typed(s, "wmjt") == "我们今天");
    CHECK(typed(s, "zhonghuarmghg") == "中华人民共和国");
    typed(s, "zhongg");
    CHECK(std::string(msime_preedit(s)) == "zhong g");
    typed(s, "tingduod");
    CHECK(std::string(msime_preedit(s)) == "ting duo d");
}

void a_typed_separator_is_not_read_across(MsimeSession *s) {
    typed(s, "tinh'duodr");
    CHECK(std::string(msime_preedit(s)).find("ting duo") == std::string::npos);
}

void a_word_the_user_made_keeps_its_abbreviation(MsimeSession *s) {
    CHECK(msime_user_add_word(s, "zhang'wen'qian", "张雯倩") == 1);
    CHECK(typed(s, "zhangwqian") == "张雯倩");
}

void every_behaviour_holds(MsimeSession *s, bool modelled) {
    keys_beside_the_meant_ones_still_read_as_the_sentence(s, modelled);
    one_lost_letter_is_put_back(s);
    backspace_and_retyping_follow_the_keys(s);
    abbreviations_and_unfinished_input_are_left_alone(s);
    if (modelled) initials_typed_on_purpose_keep_their_reading(s);
    a_typed_separator_is_not_read_across(s);
}

} // namespace

int main(int argc, char **argv) {
    Fixture fixture(argc, argv, "scattered_initials");
    MsimeSession *s = fixture.s;
    CHECK(msime_set_option_by_key(s, "quanpin.autocorrect_neighbor", 1) == 1);
    every_behaviour_holds(s, false);
    MsimeLanguageModel *model = msime_language_model_open((fixture.dict_dir + "/../model/sc.lm").c_str());
    CHECK(model);
    msime_set_language_model(s, model);
    every_behaviour_holds(s, true);
    a_word_the_user_made_keeps_its_abbreviation(s);
    the_keys_can_still_go_up_as_typed(s);
    msime_set_language_model(s, nullptr);
    return report();
}
