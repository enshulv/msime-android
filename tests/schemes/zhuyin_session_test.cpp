#include "support.h"

#include "msime/capi/dictionary.h"
#include "msime/capi/english.h"
#include "msime/capi/zhuyin.h"

namespace {

std::string preedit(MsimeSession *s) {
    return msime_preedit(s);
}

void keys(MsimeSession *s, const std::string &typed) {
    for (char ch : typed) {
        if (ch == ' ')
            msime_space(s);
        else
            msime_input_letter(s, ch);
    }
}

void reset(MsimeSession *s) {
    msime_clear(s);
    msime_clear_user_data(s);
    msime_set_option(s, 10, 1);
}

std::string shown(MsimeSession *s, const std::string &typed) {
    msime_clear(s);
    keys(s, typed);
    return preedit(s);
}

int position_of(MsimeSession *s, const std::string &text) {
    for (int i = 1; i < msime_candidate_count(s); ++i) {
        if (text == msime_candidate_text(s, i)) return i;
    }
    return -1;
}

std::string revise(MsimeSession *s, const std::string &text) {
    const int at = position_of(s, text);
    CHECK(at >= 1);
    return at < 1 ? "missing" : msime_select(s, at);
}

struct Pressed {
    int outcome;
    std::string committed;
};

enum Kind { kChar, kSpace, kEnter, kBackspace, kEscape, kTab, kUp, kDown, kLeft };
enum Outcome { kPass, kHandled, kOpenList };
constexpr unsigned kShift = 1, kCtrl = 2;

Pressed press(MsimeSession *s, int kind, char ch = 0, unsigned modifiers = 0) {
    const int outcome = msime_zhuyin_key(s, kind, ch, modifiers, 0);
    return {outcome, msime_key_commit(s)};
}

void type_hardware(MsimeSession *s, const std::string &typed) {
    for (char ch : typed) press(s, ch == ' ' ? kSpace : kChar, ch);
}

void composes_one_syllable(MsimeSession *s) {
    CHECK(shown(s, "su") == "ㄋㄧ");
    CHECK(shown(s, "us") == "ㄋㄧ");
    CHECK(shown(s, "sx") == "ㄌ");
    CHECK(shown(s, "suj") == "ㄋㄨ");
    CHECK(shown(s, "lc") == "ㄏㄠ");
    CHECK(shown(s, "13") == "ㄅ");
    CHECK(msime_candidate_count(s) == 0);
    CHECK(shown(s, "su3") == "你");
    CHECK(std::string(msime_raw(s)) == "su3");
    CHECK(shown(s, "us3") == "你");
    CHECK(std::string(msime_raw(s)) == "su3");
}

void erases_one_thing_at_a_time(MsimeSession *s) {
    msime_clear(s);
    keys(s, "cjl");
    CHECK(preedit(s) == "ㄏㄨㄠ");
    CHECK(msime_backspace(s) == 1);
    CHECK(preedit(s) == "ㄏㄨ");
    msime_backspace(s);
    CHECK(preedit(s) == "ㄏ");
    msime_backspace(s);
    CHECK(preedit(s).empty() && !msime_composing(s));
    keys(s, "su3cl3s");
    CHECK(preedit(s) == "你好ㄋ");
    msime_backspace(s);
    CHECK(preedit(s) == "你好");
    msime_backspace(s);
    CHECK(preedit(s) == "你");
}

void converts_the_whole_string(MsimeSession *s) {
    CHECK(shown(s, "su3cl3") == "你好");
    CHECK(shown(s, "w96j0 ") == "台灣");
    CHECK(shown(s, "w96j0 su3cl3") == "台灣你好");
    CHECK(shown(s, "su3cl3a87") == "你好嗎");
    CHECK(shown(s, "ji3g4w96j0 bp6") == "我是台灣人");
}

void first_candidate_commits_the_conversion(MsimeSession *s) {
    msime_clear(s);
    keys(s, "su3cl3s");
    CHECK(msime_candidate_count(s) > 1);
    CHECK(std::string(msime_candidate_text(s, 0)) == "你好");
    CHECK(std::string(msime_candidate_source(s, 0)) == "conversion");
    CHECK(std::string(msime_candidate_text(s, 1)) == "你好");
    CHECK(std::string(msime_select(s, 0)) == "你好");
    CHECK(!msime_composing(s));
    CHECK(std::string(msime_commit_raw(s)).empty());
}

void soft_space_commits(MsimeSession *s) {
    msime_clear(s);
    keys(s, "su3cl3");
    CHECK(std::string(msime_space(s)) == "你好");
    CHECK(!msime_composing(s));
    CHECK(std::string(msime_space(s)) == " ");
}

void tone_keys_belong_to_the_application_without_a_syllable(MsimeSession *s) {
    msime_clear(s);
    for (char ch : std::string("3467")) {
        CHECK(msime_input_letter(s, ch) == 0);
        CHECK(msime_input_digit(s, ch) == 0);
    }
    CHECK(!msime_composing(s));
    keys(s, "su3");
    msime_input_letter(s, '4');
    CHECK(preedit(s) == "你");
}

void revision_keeps_composing(MsimeSession *s) {
    msime_set_option(s, 10, 0);
    keys(s, "su3cl3");
    const int whole = position_of(s, "你好");
    const int other = position_of(s, "妳好");
    const int last = position_of(s, "好");
    CHECK(whole == 1 && other > whole && last > other);
    CHECK(revise(s, "妳好").empty());
    CHECK(preedit(s) == "妳好" && msime_composing(s));
    CHECK(std::string(msime_candidate_text(s, 0)) == "妳好");
    keys(s, "a87");
    CHECK(preedit(s).rfind("妳好", 0) == 0);
    msime_backspace(s);
    CHECK(preedit(s) == "妳好");
    msime_backspace(s);
    CHECK(preedit(s) == "你");
    keys(s, "cl3");
    CHECK(preedit(s) == "你好");

    msime_clear(s);
    keys(s, "su3cl3a87");
    CHECK(revise(s, "嘛").empty());
    CHECK(preedit(s) == "你好嘛");
    CHECK(std::string(msime_select(s, 0)) == "你好嘛");
}

void a_later_revision_replaces_the_overlapping_one(MsimeSession *s) {
    msime_set_option(s, 10, 0);
    keys(s, "su3cl3");
    CHECK(revise(s, "妳好").empty());
    CHECK(revise(s, "你好").empty());
    CHECK(preedit(s) == "你好");
}

void the_twenty_first_syllable_commits_the_leftmost_word(MsimeSession *s) {
    for (int i = 0; i < 20; ++i) keys(s, "su3");
    CHECK(std::string(msime_key_commit(s)).empty());
    keys(s, "su3");
    CHECK(std::string(msime_key_commit(s)) == "你");
    std::string twenty;
    for (int i = 0; i < 20; ++i) twenty += "你";
    CHECK(preedit(s) == twenty);
}

void the_twenty_first_first_tone_syllable_also_commits(MsimeSession *s) {
    for (int i = 0; i < 20; ++i) keys(s, "18 ");
    keys(s, "18");
    CHECK(!std::string(msime_space(s)).empty());
    CHECK(msime_composing(s) == 1);
}

void external_candidates_stay_out(MsimeSession *s) {
    keys(s, "su3cl3");
    const int count = msime_candidate_count(s);
    msime_submit_candidate(s, msime_composition_version(s), "cloud", "cloud", "", 0);
    CHECK(msime_candidate_count(s) == count);
}

void output_is_never_converted(MsimeSession *s) {
    msime_set_option(s, 13, 1);
    CHECK(shown(s, "w96j0 ") == "台灣");
    CHECK(revise(s, "臺灣").empty());
    CHECK(preedit(s) == "臺灣");
    msime_set_option(s, 13, 0);
}

void revisions_are_learned_and_whole_commits_are_not(MsimeSession *s) {
    keys(s, "su3cl3");
    msime_select(s, 0);
    CHECK(msime_user_word_count(s) == 0);

    msime_set_option(s, 10, 0);
    keys(s, "su3cl3");
    revise(s, "妳好");
    msime_select(s, 0);
    CHECK(msime_user_word_count(s) == 0);
    CHECK(shown(s, "su3cl3") == "你好");
    msime_set_option(s, 10, 1);

    msime_clear(s);
    keys(s, "su3cl3");
    revise(s, "妳好");
    msime_select(s, 0);
    CHECK(msime_user_word_count(s) == 0);
    CHECK(shown(s, "su3cl3") == "妳好");
    CHECK(std::string(msime_candidate_text(s, 1)) == "妳好");
    CHECK(std::string(msime_candidate_text(s, 2)) == "你好");
    msime_set_option(s, 10, 0);
    CHECK(shown(s, "su3cl3") == "妳好");
    msime_set_option(s, 10, 1);
    CHECK(msime_delete_candidate(s, "妳好") == 1);
    CHECK(preedit(s) == "你好");
}

void listed_words_can_be_pinned(MsimeSession *s) {
    keys(s, "su3cl3");
    CHECK(msime_pin_candidate(s, "妳好") == 1);
    CHECK(preedit(s) == "妳好");
    CHECK(msime_pin_candidate(s, "你好") == 1);
    CHECK(preedit(s) == "你好");
    CHECK(msime_user_word_count(s) == 0);
}

void a_word_only_the_user_has_takes_part(MsimeSession *s) {
    CHECK(msime_user_add_word(s, "ㄋㄧˇ ㄏㄠˇ", "擬郝") == 1);
    CHECK(shown(s, "su3cl3") == "你好");
    CHECK(position_of(s, "擬郝") >= 1);
}

void learned_words_carry_into_longer_conversions(MsimeSession *s) {
    keys(s, "w96j0 ");
    revise(s, "臺灣");
    msime_select(s, 0);
    CHECK(shown(s, "w96j0 su3cl3") == "臺灣你好");
}

void a_deleted_builtin_word_leaves_the_conversion_and_the_list(MsimeSession *s) {
    keys(s, "su3cl3");
    CHECK(msime_delete_candidate(s, "你好") == 1);
    CHECK(preedit(s) != "你好");
    CHECK(position_of(s, "你好") == -1);
    CHECK(shown(s, "su3cl3") != "你好");
    CHECK(msime_user_add_word(s, "ㄋㄧˇ ㄏㄠˇ", "你好") == 1);
    msime_clear(s);
    keys(s, "su3cl3");
    CHECK(position_of(s, "你好") >= 1);
}

void deleted_words_are_not_put_together_again(MsimeSession *s) {
    for (bool forgotten = true; forgotten;) {
        forgotten = false;
        msime_clear(s);
        keys(s, "su3cl3");
        for (int i = 1; i < msime_candidate_count(s) && !forgotten; ++i) {
            const std::string text = msime_candidate_text(s, i);
            if (text.size() == std::string("你好").size()) forgotten = msime_delete_candidate(s, text.c_str()) == 1;
        }
    }
    CHECK(shown(s, "su3cl3") != "你好");
    CHECK(preedit(s).size() == std::string("你好").size());
}

void a_deleted_word_is_still_spelled_inside_longer_input(MsimeSession *s) {
    constexpr int kZhuyinKind = 7;
    CHECK(msime_dictionary_delete(s, kZhuyinKind, "ㄋㄧˇ ㄏㄠˇ", "你好") == 0);
    CHECK(shown(s, "su3cl3") != "你好");
    CHECK(shown(s, "su3cl3a87") == "你好嗎");
}

void listed_words_cannot_be_fixed(MsimeSession *s) {
    keys(s, "su3cl3");
    const int at = position_of(s, "妳好");
    CHECK(at >= 1);
    CHECK((msime_candidate_actions(s, at) & 2) == 0);
    CHECK((msime_candidate_actions(s, at) & 1) != 0);
    CHECK((msime_candidate_actions(s, at) & 4) != 0);
    CHECK(msime_fix_candidate(s, "妳好", 1) == 0);
    CHECK(msime_candidate_actions(s, 0) == 0);
}

void a_single_character_offers_to_forget_only_after_it_was_learned(MsimeSession *s) {
    keys(s, "su3");
    const std::string second = msime_candidate_text(s, 2);
    CHECK((msime_candidate_actions(s, 2) & (4 | 8)) == 0);
    revise(s, second);
    msime_select(s, 0);
    msime_clear(s);
    keys(s, "su3");
    CHECK(preedit(s) == second);
    CHECK((msime_candidate_actions(s, position_of(s, second)) & (4 | 8)) == 8);
}

void the_frequency_settings_apply_to_zhuyin(MsimeSession *s) {
    CHECK(msime_set_option_by_key(s, "frequency_adjustment.mode", 0) == 1);
    keys(s, "su3cl3");
    revise(s, "妳好");
    msime_select(s, 0);
    CHECK(shown(s, "su3cl3") == "你好");
    CHECK(msime_set_option_by_key(s, "frequency_adjustment.mode", 4) == 1);
    CHECK(msime_set_option_by_key(s, "frequency_adjustment.trigger_count", 2) == 1);
    msime_clear(s);
    keys(s, "su3cl3");
    revise(s, "妳好");
    msime_select(s, 0);
    CHECK(shown(s, "su3cl3") == "你好");
    msime_clear(s);
    keys(s, "su3cl3");
    revise(s, "妳好");
    msime_select(s, 0);
    CHECK(shown(s, "su3cl3") == "妳好");
    CHECK(msime_set_option_by_key(s, "frequency_adjustment.trigger_count", 1) == 1);
}

void hardware_keys_drive_the_composition(MsimeSession *s) {
    msime_set_option(s, 10, 0);
    type_hardware(s, "su3cl3");
    CHECK(preedit(s) == "你好");
    CHECK(press(s, kSpace, ' ').outcome == kOpenList && preedit(s) == "你好");
    CHECK(press(s, kLeft).outcome == kHandled && preedit(s) == "你好");
    CHECK(press(s, kChar, 'a', kCtrl).outcome == kPass && preedit(s) == "你好");
    const Pressed shifted = press(s, kChar, 'A', kShift);
    CHECK(shifted.outcome == kPass && shifted.committed == "你好" && !msime_composing(s));

    type_hardware(s, "s");
    const Pressed dropped = press(s, kChar, 'A', kShift);
    CHECK(dropped.outcome == kPass && dropped.committed.empty() && !msime_composing(s));

    type_hardware(s, "s");
    const Pressed cancelled = press(s, kEnter);
    CHECK(cancelled.outcome == kHandled && cancelled.committed.empty() && !msime_composing(s));

    type_hardware(s, "w96j0 ");
    CHECK(preedit(s) == "台灣");
    CHECK(press(s, kChar, '[').committed == "台灣「");
    CHECK(!msime_composing(s));
    CHECK(press(s, kChar, '>').committed == "。");

    type_hardware(s, "su3cl3s");
    CHECK(press(s, kChar, '<').committed == "你好，");

    type_hardware(s, "su3");
    const Pressed digit = press(s, kChar, '3');
    CHECK(digit.outcome == kPass && digit.committed == "你" && !msime_composing(s));

    type_hardware(s, "su3");
    CHECK(press(s, kEscape).outcome == kHandled && !msime_composing(s));
}

void other_schemes_leave_hardware_keys_alone(MsimeSession *s) {
    msime_set_scheme(s, 0);
    CHECK(press(s, kChar, 'a').outcome == kPass);
    CHECK(!msime_composing(s));
    msime_set_scheme(s, 4);
}

void only_chinese_input_with_the_zhuyin_scheme_is_active(MsimeSession *s) {
    CHECK(msime_zhuyin_active(s) == 1);
    msime_set_mode(s, 1);
    CHECK(msime_zhuyin_active(s) == 0);
    msime_set_mode(s, 0);
    msime_set_scheme(s, 0);
    CHECK(msime_zhuyin_active(s) == 0);
    msime_set_scheme(s, 4);
    CHECK(msime_zhuyin_active(s) == 1);
    CHECK(msime_zhuyin_active(nullptr) == 0);
}

void entering_commits_the_conversion_and_drops_the_open_syllable(MsimeSession *s) {
    msime_clear(s);
    keys(s, "su3cl3s");
    CHECK(std::string(msime_enter(s)) == "你好");
    CHECK(!msime_composing(s));
    keys(s, "s");
    CHECK(std::string(msime_enter(s)) == "");
    CHECK(!msime_composing(s));
    keys(s, "su3cl");
    CHECK(std::string(msime_enter(s)) == "你");
    CHECK(!msime_composing(s));
    keys(s, "g");
    CHECK(std::string(msime_enter(s)) == "");
    CHECK(!msime_composing(s));
}

void switching_language_or_scheme_clears(MsimeSession *s) {
    keys(s, "su3");
    msime_set_scheme(s, 0);
    CHECK(!msime_composing(s));
    msime_set_scheme(s, 4);
    keys(s, "su3");
    msime_set_mode(s, 1);
    CHECK(!msime_composing(s));
    keys(s, "su3");
    CHECK(preedit(s) == "su");
    msime_set_mode(s, 0);
}

void without_a_dictionary_the_symbols_are_committed() {
    MsimeSession *s = msime_create();
    msime_set_scheme(s, 4);
    keys(s, "13");
    CHECK(preedit(s) == "ㄅˇ");
    CHECK(msime_candidate_count(s) == 0);
    keys(s, "su3");
    CHECK(preedit(s) == "ㄅˇㄋㄧˇ");
    CHECK(press(s, kEnter).committed == "ㄅˇㄋㄧˇ");
    msime_destroy(s);
}

} // namespace

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "zhuyin_session");
        MsimeSession *s = fixture.s;
        const std::string zhuyin = fixture.dict_dir + "/zhuyin.msd";
        CHECK(msime_load_zhuyin_dict(s, zhuyin.c_str()) == 1);
        msime_set_scheme(s, 4);
        for (auto *test : {composes_one_syllable,
                           erases_one_thing_at_a_time,
                           converts_the_whole_string,
                           first_candidate_commits_the_conversion,
                           soft_space_commits,
                           tone_keys_belong_to_the_application_without_a_syllable,
                           revision_keeps_composing,
                           a_later_revision_replaces_the_overlapping_one,
                           the_twenty_first_syllable_commits_the_leftmost_word,
                           the_twenty_first_first_tone_syllable_also_commits,
                           external_candidates_stay_out,
                           output_is_never_converted,
                           revisions_are_learned_and_whole_commits_are_not,
                           listed_words_can_be_pinned,
                           a_word_only_the_user_has_takes_part,
                           hardware_keys_drive_the_composition,
                           other_schemes_leave_hardware_keys_alone,
                           switching_language_or_scheme_clears,
                           only_chinese_input_with_the_zhuyin_scheme_is_active,
                           learned_words_carry_into_longer_conversions,
                           a_deleted_builtin_word_leaves_the_conversion_and_the_list,
                           deleted_words_are_not_put_together_again,
                           a_deleted_word_is_still_spelled_inside_longer_input,
                           listed_words_cannot_be_fixed,
                           a_single_character_offers_to_forget_only_after_it_was_learned,
                           the_frequency_settings_apply_to_zhuyin,
                           entering_commits_the_conversion_and_drops_the_open_syllable}) {
            reset(s);
            test(s);
        }
    }
    without_a_dictionary_the_symbols_are_committed();
    return report();
}
