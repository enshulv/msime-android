#include "grid_fixture.h"

#include "msime/capi/english.h"
#include "msime/capi/nine_key.h"

#include <vector>

using grid_fixture::list;
using grid_fixture::type;
using grid_fixture::typed;

static std::vector<std::string> choices(MsimeSession *s) {
    std::vector<std::string> out;
    const int count = msime_grid_choice_count(s);
    for (int i = 0; i < count; ++i) out.emplace_back(msime_grid_choice_text(s, i));
    return out;
}

static bool offers(MsimeSession *s, const std::string &text) {
    for (const auto &choice : choices(s)) {
        if (choice == text) return true;
    }
    return false;
}

static std::string choose(MsimeSession *s, const std::string &text) {
    const auto offered = choices(s);
    for (size_t i = 0; i < offered.size(); ++i) {
        if (offered[i] == text) return msime_grid_choose(s, static_cast<int>(i));
    }
    CHECK(!"choice is offered");
    return {};
}

static std::string spelled(MsimeSession *s) {
    return msime_grid_spelled(s);
}

static void offers_syllables_letters_and_digit() {
    grid_fixture::Session session("grid_choices_list", grid_fixture::words_a());
    MsimeSession *s = session.s;

    typed(s, "64");
    const auto offered = choices(s);
    CHECK(!offered.empty() && offered.front() == "ni");
    for (const char *syllable : {"mi", "min", "niu", "ming", "o"}) CHECK(offers(s, syllable));
    CHECK(offered.size() > 4 &&
          std::vector<std::string>(offered.end() - 4, offered.end()) == std::vector<std::string>({"M", "N", "O", "6"}));
    typed(s, "64'");
    for (const auto &choice : choices(s)) CHECK(choice.size() <= 2);
}

static void orders_by_coverage_length_then_frequency() {
    grid_fixture::Words words;
    words.pinyin = {{"shi", "是", 1000}, {"qi", "其", 900}, {"si", "四", 800}, {"ri", "日", 700}, {"pi", "批", 600}};
    grid_fixture::Session session("grid_choices_order", words);
    MsimeSession *s = session.s;

    typed(s, "74");
    const auto offered = choices(s);
    CHECK(offered.size() > 5 && std::vector<std::string>(offered.begin(), offered.begin() + 5) ==
                                    std::vector<std::string>({"qi", "si", "ri", "pi", "shi"}));
}

static void locking_narrows_candidates() {
    grid_fixture::Session session("grid_choices_lock", grid_fixture::words_a());
    MsimeSession *s = session.s;

    typed(s, "64");
    CHECK(choose(s, "ni").empty());
    CHECK_TEXT(spelled(s), "ni");
    CHECK_TEXT(list(s), "你");
    type(s, "426");
    CHECK_TEXT(spelled(s), "ni'426");
    for (const char *choice : {"hao", "gao", "han", "G", "H"}) CHECK(offers(s, choice));
    CHECK(!offers(s, "4"));
    CHECK_TEXT(list(s, 1), "你好");
    CHECK_TEXT(std::string(msime_select(s, 0)), "你好");

    typed(s, "64426");
    choose(s, "ni");
    choose(s, "hao");
    CHECK_TEXT(std::string(msime_select(s, 1)), "");
    CHECK_TEXT(std::string(msime_picked_text(s)), "你");
    CHECK_TEXT(spelled(s), "hao");
    CHECK_TEXT(std::string(msime_space(s)), "你好");

    typed(s, "6");
    choose(s, "ming");
    CHECK_TEXT(std::string(msime_raw(s)), "6464");
    CHECK_TEXT(spelled(s), "ming");
    msime_backspace(s);
    CHECK_TEXT(std::string(msime_raw(s)), "6");

    typed(s, "64");
    choose(s, "M");
    CHECK_TEXT(spelled(s), "m4");
    CHECK_TEXT(list(s), "米");

    typed(s, "64");
    CHECK(choose(s, "6") == "6");
    CHECK_TEXT(std::string(msime_raw(s)), "4");

    typed(s, "6464224");
    choose(s, "ning");
    CHECK_TEXT(spelled(s), "ning'224");
    choose(s, "bai");
    CHECK_TEXT(spelled(s), "ning'bai");
    choose(s, "cai");
    CHECK_TEXT(spelled(s), "ning'cai");
}

static void backspace_undoes_the_last_step() {
    grid_fixture::Session session("grid_choices_undo", grid_fixture::words_a());
    MsimeSession *s = session.s;

    typed(s, "64'");
    msime_backspace(s);
    CHECK_TEXT(std::string(msime_raw(s)), "64");

    typed(s, "64'");
    choose(s, "ni");
    CHECK_TEXT(spelled(s), "ni");
    msime_backspace(s);
    CHECK_TEXT(spelled(s), "64'");
    msime_backspace(s);
    CHECK_TEXT(spelled(s), "64");

    typed(s, "6464224");
    choose(s, "ning");
    msime_backspace(s);
    CHECK_TEXT(spelled(s), "ning'22");

    typed(s, "644");
    choose(s, "N");
    type(s, "4");
    msime_backspace(s);
    CHECK_TEXT(spelled(s), "n44");
    msime_backspace(s);
    CHECK_TEXT(spelled(s), "644");
}

static void edits_at_the_caret() {
    grid_fixture::Session session("grid_choices_caret", grid_fixture::words_a());
    MsimeSession *s = session.s;

    typed(s, "64526");
    CHECK(msime_grid_move_caret(s, 3) == 1);
    msime_backspace(s);
    type(s, "4");
    CHECK_TEXT(std::string(msime_raw(s)), "64426");
    CHECK_TEXT(list(s, 1), "你好");
    CHECK(msime_grid_caret(s) == 3);
    CHECK(msime_grid_delete_next(s) == 1);
    CHECK_TEXT(std::string(msime_raw(s)), "6446");

    msime_grid_move_caret(s, 0);
    CHECK(msime_backspace(s) == 1);
    CHECK_TEXT(std::string(msime_raw(s)), "6446");

    typed(s, "64426");
    choose(s, "ni");
    msime_grid_move_caret(s, 1);
    CHECK(msime_input_letter(s, '\'') == 1);
    CHECK_TEXT(spelled(s), "6'4426");

    typed(s, "64426");
    choose(s, "ni");
    choose(s, "hao");
    msime_grid_move_caret(s, 2);
    CHECK(msime_input_letter(s, '\'') == 0);
}

static void punctuation_commits_every_part() {
    grid_fixture::Session session("grid_choices_all", grid_fixture::words_a());
    MsimeSession *s = session.s;

    typed(s, "64426");
    CHECK_TEXT(std::string(msime_grid_commit_all(s)), "你好");
    typed(s, "6442677");
    CHECK_TEXT(std::string(msime_grid_commit_all(s)), "你好QQ");
    CHECK(msime_composing(s) == 0);

    for (const auto end : {msime_finish, msime_enter}) {
        typed(s, "6442677");
        CHECK_TEXT(std::string(end(s)), "你好QQ");
        CHECK(msime_composing(s) == 0);
    }
}

static void precise_spelling_does_not_guess() {
    grid_fixture::Session session("grid_choices_precise", grid_fixture::words_b());
    MsimeSession *s = session.s;
    CHECK(msime_set_option_by_key(s, "android.nine_key_precise", 1) == 1);

    typed(s, "2");
    CHECK(choices(s) == std::vector<std::string>({"A", "B", "C"}));

    typed(s, "4363");
    CHECK(choices(s) == std::vector<std::string>({"hen", "gen", "ge", "he", "G", "H"}));
    CHECK(list(s).find("很饿") != std::string::npos);
    CHECK(list(s).find("很多") != std::string::npos);
    CHECK(list(s).find("哥们") == std::string::npos);

    typed(s, "436");
    CHECK(choose(s, "G").empty());
    CHECK_TEXT(std::string(msime_raw(s)), "436");
    CHECK_TEXT(std::string(msime_preedit(s)), "g'en");
    CHECK_TEXT(list(s, 1), "感恩");

    typed(s, "9663654684");
    CHECK(list(s).find("我们今提") < list(s).find("我们今天"));
}

static void exact_letters_survive_cutting_locking_and_undoing() {
    grid_fixture::Words words;
    words.pinyin = {{"ni", "你", 100}, {"mi", "米", 200}, {"ni'hao", "你好", 1000}, {"mi'gao", "米糕", 900}};
    grid_fixture::Session session("grid_choices_exact", words);
    MsimeSession *s = session.s;
    const auto only_n = [s] { return !has_candidate(s, "米") && !has_candidate(s, "米糕") && !offers(s, "mi"); };

    typed(s, "N4426");
    CHECK(only_n());
    CHECK(has_candidate(s, "你好"));
    typed(s, "N4'426");
    CHECK(only_n());
    msime_backspace(s);
    CHECK(only_n());
    typed(s, "N4426");
    choose(s, "ni");
    CHECK_TEXT(spelled(s), "ni'426");
    msime_backspace(s);
    CHECK(only_n());
    CHECK(has_candidate(s, "你好"));
}

int main() {
    exact_letters_survive_cutting_locking_and_undoing();
    precise_spelling_does_not_guess();
    offers_syllables_letters_and_digit();
    orders_by_coverage_length_then_frequency();
    locking_narrows_candidates();
    backspace_undoes_the_last_step();
    edits_at_the_caret();
    punctuation_commits_every_part();
    return report();
}
