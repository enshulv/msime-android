#include "grid_fixture.h"
#include "helpcode_support.h"

#include "msime/capi/nine_key.h"
#include "msime/capi/peel.h"

using grid_fixture::type;

namespace {

std::string shown(MsimeSession *s) {
    std::string out = std::string(msime_raw(s)) + "/" + msime_preedit(s) + "/" + msime_grid_spelled(s);
    for (int i = 0; i < msime_candidate_count(s); ++i) out += std::string("/") + msime_candidate_text(s, i);
    return out;
}

void letters_go_one_by_one_and_all_come_back() {
    grid_fixture::Session owned("peel_letters", grid_fixture::words_a());
    MsimeSession *session = owned.s;
    msime_set_scheme(session, 0);
    for (const char *keys : {"nihao", "niHAO", "ni'hao"}) {
        msime_clear(session);
        type(session, keys);
        const std::string whole = shown(session);
        const std::string raw = msime_raw(session);
        CHECK(msime_peel_begin(session) == static_cast<int>(raw.size()));
        msime_peel(session, 2);
        CHECK_TEXT(msime_raw(session), raw.substr(0, raw.size() - 2));
        msime_peel(session, 1);
        CHECK_TEXT(msime_raw(session), raw.substr(0, raw.size() - 1));
        msime_peel(session, 100);
        CHECK(!msime_composing(session));
        msime_peel(session, 0);
        CHECK_TEXT(shown(session), whole);
        msime_peel_end(session);
        msime_peel(session, 2);
        CHECK_TEXT(shown(session), whole);
    }
}

void a_chosen_reading_comes_back_with_its_digits() {
    grid_fixture::Session owned("peel_grid", grid_fixture::words_a());
    MsimeSession *session = owned.s;
    type(session, "64426");
    CHECK(msime_grid_choice_count(session) > 0);
    msime_grid_choose(session, 0);
    const std::string whole = shown(session);
    CHECK(msime_peel_begin(session) == 5);
    msime_peel(session, 4);
    CHECK(std::string(msime_raw(session)).size() == 1);
    msime_peel(session, 0);
    CHECK_TEXT(shown(session), whole);
    msime_peel_end(session);
}

void an_open_helpcode_is_not_peeled() {
    grid_fixture::Session owned("peel_helpcode", grid_fixture::words_a());
    MsimeSession *session = owned.s;
    CHECK(msime_set_helpcode(session, write_table("peel", "你=ab\n").c_str()) == 1);
    msime_set_grid(session, 1);
    turn_on(session, {"android.grid_helpcode", "helpcode.quanpin_helpcode"});
    type(session, "bugao");
    CHECK(msime_peel_begin(session) == 5);
    CHECK(msime_input_letter(session, '|') == 1);
    type(session, "a");
    const std::string whole = shown(session);
    CHECK(msime_peel_begin(session) == 0);
    CHECK(!msime_peel(session, 1));
    CHECK_TEXT(shown(session), whole);
}

void only_the_keys_before_a_moved_caret_go() {
    grid_fixture::Session owned("peel_caret", grid_fixture::words_a());
    MsimeSession *session = owned.s;
    type(session, "64426");
    CHECK(msime_grid_move_caret(session, 2));
    const std::string whole = shown(session);
    CHECK(msime_peel_begin(session) == 2);
    CHECK(msime_peel(session, 1));
    CHECK_TEXT(msime_raw(session), "6426");
    CHECK(msime_peel(session, 100));
    CHECK_TEXT(msime_raw(session), "426");
    CHECK(msime_peel(session, 0));
    CHECK_TEXT(shown(session), whole);
    CHECK(msime_grid_caret(session) == 2);
    msime_peel_end(session);
    CHECK(msime_grid_move_caret(session, 0));
    CHECK(msime_peel_begin(session) == 0);
    CHECK(!msime_peel(session, 1));
    CHECK_TEXT(msime_raw(session), "64426");
}

void letters_already_dealt_with_never_come_back() {
    grid_fixture::Session owned("peel_stale", grid_fixture::words_a());
    MsimeSession *session = owned.s;
    msime_set_scheme(session, 0);
    type(session, "nihao");
    CHECK(msime_peel_begin(session) == 5);
    CHECK(msime_peel(session, 1));
    msime_select(session, 0);
    const std::string after = shown(session);
    CHECK(!msime_peel(session, 2));
    CHECK(!msime_peel(session, 0));
    CHECK_TEXT(shown(session), after);

    msime_clear(session);
    type(session, "nihao");
    CHECK(msime_peel_begin(session) == 5);
    CHECK(msime_peel(session, 2));
    type(session, "a");
    CHECK(!msime_peel(session, 0));
    CHECK_TEXT(msime_raw(session), "niha");
}

void where_the_keys_were_struck_comes_back_too() {
    grid_fixture::Session owned(
        "peel_landing",
        {{{"wo'men", "我们", 100000}, {"xi", "西", 3000}, {"juan", "卷", 100}, {"xi'huan", "喜欢", 50000}}, {}});
    MsimeSession *session = owned.s;
    msime_set_scheme(session, 1);
    type(session, "womfxi");
    msime_land_next_letter(session, 'h', 60);
    type(session, "jr");
    const std::string whole = shown(session);
    CHECK(whole.find("喜欢") != std::string::npos);
    CHECK(msime_peel_begin(session) == 8);
    CHECK(msime_peel(session, 2));
    CHECK(msime_peel(session, 0));
    CHECK_TEXT(shown(session), whole);
    msime_peel_end(session);
}

void nothing_is_kept_without_a_composition() {
    grid_fixture::Session owned("peel_empty", grid_fixture::words_a());
    MsimeSession *session = owned.s;
    CHECK(msime_peel_begin(session) == 0);
    msime_peel(session, 1);
    CHECK(!msime_composing(session));
}

} // namespace

int main() {
    letters_go_one_by_one_and_all_come_back();
    a_chosen_reading_comes_back_with_its_digits();
    an_open_helpcode_is_not_peeled();
    only_the_keys_before_a_moved_caret_go();
    letters_already_dealt_with_never_come_back();
    where_the_keys_were_struck_comes_back_too();
    nothing_is_kept_without_a_composition();
    return report();
}
