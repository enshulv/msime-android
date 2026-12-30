#include "msime/capi/helpcode.h"
#include "msime/capi/leave.h"
#include "msime/capi/nine_key.h"
#include "msime/capi/punctuation.h"
#include "msime/types/bridge_enums.h"
#include "support.h"

#include <fstream>
#include <iterator>

namespace {

using msime::Departure;

int index_of(MsimeSession *s, const std::string &text) {
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (text == msime_candidate_text(s, i)) return i;
    }
    return -1;
}

std::string listed(MsimeSession *s) {
    return join_candidates(s, 1000);
}

std::string picked(MsimeSession *s) {
    return msime_picked_text(s);
}

std::string raw(MsimeSession *s) {
    return msime_raw(s);
}

std::string pick(MsimeSession *s, const std::string &text) {
    const int index = index_of(s, text);
    if (index < 0) std::printf("%s offers %s\n", msime_raw(s), join_candidates(s).c_str());
    CHECK(index >= 0);
    return msime_select(s, index);
}

void start(MsimeSession *s, const std::string &keys, int scheme = 0) {
    msime_clear(s);
    msime_set_scheme(s, scheme);
    for (char ch : keys) {
        if (ch >= '0' && ch <= '9')
            msime_input_digit(s, ch);
        else
            msime_input_letter(s, ch);
    }
}

void hold(MsimeSession *s) {
    start(s, "nihaoshijie");
    CHECK(pick(s, "你好") == "");
}

struct Departed {
    std::string text;
    bool passes_key;
    std::string spelled;
};

Departed leave(MsimeSession *s, Departure departure) {
    int passes = 0;
    const char *spelled = "";
    const std::string text = msime_leave(s, static_cast<int>(departure), 0, nullptr, &passes, &spelled);
    CHECK(msime_composing(s) == 0);
    CHECK(picked(s) == "");
    return {text, passes != 0, spelled};
}

std::string exported(MsimeSession *s) {
    const std::string path = "picked_words_export";
    CHECK(msime_export_user_data(s, path.c_str()) == 1);
    std::ifstream file(path, std::ios::binary);
    std::string content((std::istreambuf_iterator<char>(file)), std::istreambuf_iterator<char>());
    file.close();
    std::filesystem::remove(path);
    return content;
}

void a_partial_pick_stays_in_the_composition(MsimeSession *s) {
    hold(s);
    CHECK(msime_composing(s) == 1);
    CHECK(picked(s) == "你好");
    CHECK(raw(s) == "shijie");
    CHECK(has_candidate(s, "世界"));
    CHECK(pick(s, "世界") == "你好世界");
    CHECK(msime_composing(s) == 0);
    CHECK(picked(s) == "");
}

void a_whole_pick_commits_at_once(MsimeSession *s) {
    start(s, "nihao");
    CHECK(pick(s, "你好") == "你好");
    CHECK(msime_composing(s) == 0);
    CHECK(picked(s) == "");
}

void backspace_returns_one_pick_at_a_time(MsimeSession *s) {
    start(s, "nihaoshijie");
    const std::string first = listed(s);
    CHECK(pick(s, "你") == "");
    const std::string second = listed(s);
    CHECK(pick(s, "好") == "");
    CHECK(picked(s) == "你好");
    CHECK(msime_backspace(s) == 1);
    CHECK(picked(s) == "你");
    CHECK(raw(s) == "haoshijie");
    CHECK(listed(s) == second);
    CHECK(msime_backspace(s) == 1);
    CHECK(picked(s) == "你");
    CHECK(raw(s) == "haoshiji");
    while (!raw(s).empty()) msime_backspace(s);
    CHECK(picked(s) == "你");
    CHECK(msime_backspace(s) == 1);
    CHECK(picked(s) == "");
    CHECK(raw(s) == "ni");
}

void letters_typed_after_a_pick_are_deleted_before_it_is_returned(MsimeSession *s) {
    hold(s);
    const std::string kept = picked(s);
    const std::string left = raw(s);
    msime_input_letter(s, 'a');
    CHECK(msime_backspace(s) == 1);
    CHECK(picked(s) == kept);
    CHECK(raw(s) == left);
}

void every_departure_keeps_the_picked_words(MsimeSession *s) {
    for (const Departure departure : {Departure::InputSwitched, Departure::FieldLeft}) {
        hold(s);
        const Departed left = leave(s, departure);
        CHECK(left.text == "你好shijie");
        CHECK(left.spelled == "你好shijie");
    }
    for (const Departure departure : {Departure::Confirmed, Departure::HardwareConfirmed}) {
        hold(s);
        const Departed left = leave(s, departure);
        CHECK(left.text == "你好shijie");
        CHECK(!left.passes_key);
    }
    hold(s);
    CHECK(leave(s, Departure::FullPinyinRequested).text == "你好shijie");
    hold(s);
    CHECK(leave(s, Departure::SoftKeyboardTookOver).text == "你好shijie");
    hold(s);
    CHECK(leave(s, Departure::TextInserted).text == "你好世界");
    for (const Departure departure : {Departure::Cancelled, Departure::NewInput, Departure::Replaced}) {
        hold(s);
        CHECK(leave(s, departure).text == "你好");
    }
}

void hold_picks_only(MsimeSession *s) {
    hold(s);
    msime_input_letter(s, 'a');
    while (!raw(s).empty()) msime_backspace(s);
    CHECK(picked(s) == "你好");
    CHECK(msime_composing(s) == 1);
}

void a_line_with_only_picks_left_commits_them_on_every_way_out(MsimeSession *s) {
    for (const Departure departure :
         {Departure::InputSwitched, Departure::FieldLeft, Departure::Confirmed, Departure::HardwareConfirmed,
          Departure::FullPinyinRequested, Departure::SoftKeyboardTookOver, Departure::TextInserted,
          Departure::Cancelled, Departure::NewInput, Departure::Replaced}) {
        hold_picks_only(s);
        CHECK(leave(s, departure).text == "你好");
    }
    hold_picks_only(s);
    CHECK(msime_punctuation_press(s, ',', "", "", 0, 0) == 1);
    CHECK(std::string(msime_edit_insert(s)) == "你好，");
    CHECK(msime_composing(s) == 0);
}

void enter_commits_the_letters_and_keeps_the_key(MsimeSession *s) {
    start(s, "nihao");
    const Departed left = leave(s, Departure::Confirmed);
    CHECK(left.text == "nihao");
    CHECK(!left.passes_key);
    const Departed idle = leave(s, Departure::Confirmed);
    CHECK(idle.text == "");
    CHECK(idle.passes_key);
}

void space_and_punctuation_commit_the_whole_line(MsimeSession *s) {
    hold(s);
    CHECK(std::string(msime_space(s)) == "你好世界");
    CHECK(msime_composing(s) == 0);
    hold(s);
    CHECK(msime_punctuation_press(s, ',', "", "", 0, 0) == 1);
    CHECK(std::string(msime_edit_insert(s)) == "你好世界，");
    hold(s);
    CHECK(std::string(msime_commit_raw(s)) == "你好shijie");
    start(s, "nihcbz", 1);
    CHECK(pick(s, "你好") == "");
    const std::string rest = msime_candidate_text(s, 0);
    CHECK(std::string(msime_space(s)) == "你好" + rest);
    CHECK(msime_composing(s) == 0);
}

void a_pick_of_one_character_of_a_word_is_held(MsimeSession *s) {
    start(s, "nihaoshijie");
    CHECK(std::string(msime_select_han(s, index_of(s, "你好"), 0)) == "");
    CHECK(picked(s) == "你");
    CHECK(raw(s) == "shijie");
}

void a_rejected_helpcode_letter_leaves_the_pick_alone(MsimeSession *s) {
    hold(s);
    CHECK(msime_input_paged_helpcode(s, 'q', 0) == 0);
    CHECK(picked(s) == "你好");
    CHECK(raw(s) == "shijie");
}

void nothing_is_learned_until_the_line_is_committed(MsimeSession *s) {
    CHECK(msime_clear_user_data(s) == 1);
    const std::string fresh = exported(s);
    hold(s);
    CHECK(exported(s) == fresh);
    CHECK(msime_backspace(s) == 1);
    msime_clear(s);
    CHECK(exported(s) == fresh);
    hold(s);
    CHECK(pick(s, "世界") == "你好世界");
    CHECK(exported(s) != fresh);
}

void a_committed_line_learns_as_separate_picks_did(MsimeSession *s) {
    CHECK(msime_clear_user_data(s) == 1);
    const int before = msime_user_word_count(s);
    start(s, "nihaoshijie");
    CHECK(pick(s, "你好") == "");
    CHECK(pick(s, "世界") == "你好世界");
    CHECK(msime_user_word_count(s) == before + 1);
    CHECK(std::string(msime_user_word_text(s, before)) == "你好世界");
}

void every_way_out_learns_what_it_commits(MsimeSession *s) {
    CHECK(msime_clear_user_data(s) == 1);
    const std::string fresh = exported(s);
    hold(s);
    leave(s, Departure::FieldLeft);
    CHECK(exported(s) != fresh);
}

void shuangpin_holds_picks_too(MsimeSession *s) {
    start(s, "nihcuijp", 1);
    CHECK(pick(s, "你好") == "");
    CHECK(picked(s) == "你好");
    CHECK(raw(s) == "uijp");
    CHECK(msime_backspace(s) == 1);
    CHECK(raw(s) == "nihcuijp");
}

void nine_keys_hold_picks_and_return_them(MsimeSession *s) {
    start(s, "64426744543", 2);
    const std::string typed = raw(s);
    const std::string offered = listed(s);
    CHECK(pick(s, "你好") == "");
    CHECK(picked(s) == "你好");
    CHECK(msime_backspace(s) == 1);
    CHECK(picked(s) == "");
    CHECK(raw(s) == typed);
    CHECK(listed(s) == offered);
    CHECK(pick(s, "你好") == "");
    const Departed left = leave(s, Departure::Confirmed);
    CHECK(left.text == "你好shijie");
    CHECK(!left.passes_key);
}

void taking_the_last_key_as_a_digit_keeps_the_pick(MsimeSession *s) {
    CHECK(msime_clear_user_data(s) == 1);
    start(s, "644266", 2);
    CHECK(pick(s, "你好") == "");
    std::string committed;
    for (int i = 0; i < msime_grid_choice_count(s); ++i) {
        if (std::string(msime_grid_choice_text(s, i)) == "6") {
            committed = msime_grid_choose(s, i);
            break;
        }
    }
    CHECK(committed == "你好6");
    CHECK(msime_composing(s) == 0);
    CHECK(picked(s) == "");
}

} // namespace

int main(int argc, char **argv) {
    Fixture fixture(argc, argv, "picked_words");
    MsimeSession *s = fixture.s;

    a_partial_pick_stays_in_the_composition(s);
    a_whole_pick_commits_at_once(s);
    backspace_returns_one_pick_at_a_time(s);
    letters_typed_after_a_pick_are_deleted_before_it_is_returned(s);
    every_departure_keeps_the_picked_words(s);
    a_line_with_only_picks_left_commits_them_on_every_way_out(s);
    enter_commits_the_letters_and_keeps_the_key(s);
    space_and_punctuation_commit_the_whole_line(s);
    a_pick_of_one_character_of_a_word_is_held(s);
    a_rejected_helpcode_letter_leaves_the_pick_alone(s);
    nothing_is_learned_until_the_line_is_committed(s);
    a_committed_line_learns_as_separate_picks_did(s);
    every_way_out_learns_what_it_commits(s);
    shuangpin_holds_picks_too(s);
    nine_keys_hold_picks_and_return_them(s);
    taking_the_last_key_as_a_digit_keeps_the_pick(s);

    return report();
}
