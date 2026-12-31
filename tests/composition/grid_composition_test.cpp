#include "grid_fixture.h"

#include "msime/capi/nine_key.h"

#include <random>

using grid_fixture::type;

namespace {

grid_fixture::Words words() {
    return {{{"hao", "好", 100},
             {"mi", "米", 50},
             {"ming", "明", 80},
             {"mo", "摸", 60},
             {"ni", "你", 100},
             {"ni'hao", "你好", 1000},
             {"o", "哦", 10}},
            {{"ok", "ok", 900}}};
}

std::string spelled(MsimeSession *s) {
    return msime_grid_spelled(s);
}

void clear(MsimeSession *s, const std::string &keys) {
    msime_clear(s);
    type(s, keys);
}

int candidate(MsimeSession *s, const std::string &text) {
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (text == msime_candidate_text(s, i)) return i;
    }
    return -1;
}

void select_text(MsimeSession *s, const std::string &text) {
    const int at = candidate(s, text);
    CHECK(at >= 0);
    CHECK_TEXT(std::string(msime_select(s, at)), "");
    CHECK_TEXT(std::string(msime_picked_text(s)), text);
}

void choose(MsimeSession *s, const std::string &reading) {
    for (int i = 0; i < msime_grid_choice_count(s); ++i) {
        if (reading == msime_grid_choice_text(s, i)) {
            msime_grid_choose(s, i);
            return;
        }
    }
    CHECK(!"the left column offers the reading");
}

void partial_commit_returns_the_caret_to_the_end(MsimeSession *s) {
    clear(s, "64426");
    CHECK(msime_grid_move_caret(s, 4) == 1);
    select_text(s, "你");
    CHECK_TEXT(spelled(s), "426");
    CHECK(msime_grid_caret(s) == 3);
    type(s, "4");
    CHECK_TEXT(spelled(s), "4264");
    CHECK(msime_backspace(s) == 1);
    CHECK_TEXT(std::string(msime_picked_text(s)), "你");
    CHECK_TEXT(spelled(s), "426");
}

void undoing_a_padded_lock_keeps_the_later_cut(MsimeSession *s) {
    clear(s, "6");
    choose(s, "ming");
    type(s, "'");
    CHECK_TEXT(spelled(s), "ming'");
    msime_backspace(s);
    CHECK_TEXT(spelled(s), "6'");
    msime_backspace(s);
    CHECK_TEXT(spelled(s), "6");
}

void undoing_a_lock_never_doubles_a_cut(MsimeSession *s) {
    clear(s, "64'");
    choose(s, "ni");
    type(s, "'");
    msime_backspace(s);
    CHECK_TEXT(spelled(s), "64'");
    msime_backspace(s);
    CHECK_TEXT(spelled(s), "64");
}

void rechoosing_a_padded_lock_after_a_partial_commit_drops_its_padding(MsimeSession *s) {
    clear(s, "646");
    choose(s, "ni");
    choose(s, "ming");
    CHECK_TEXT(spelled(s), "ni'ming");
    select_text(s, "你");
    CHECK_TEXT(spelled(s), "ming");
    choose(s, "mo");
    CHECK_TEXT(spelled(s), "mo");
    choose(s, "ming");
    CHECK_TEXT(spelled(s), "ming");
}

void deleting_the_only_code_between_cuts_keeps_one_cut(MsimeSession *s) {
    for (bool backwards : {false, true}) {
        clear(s, "426'4'6");
        CHECK(msime_grid_move_caret(s, backwards ? 5 : 4) == 1);
        CHECK((backwards ? msime_backspace(s) : msime_grid_delete_next(s)) == 1);
        CHECK_TEXT(spelled(s), "426'6");
        CHECK(msime_grid_caret(s) == 4);
        type(s, "2");
        CHECK_TEXT(spelled(s), "426'26");
    }
}

void a_stray_key_does_not_break_a_lock(MsimeSession *s) {
    clear(s, "64");
    choose(s, "mi");
    type(s, "77");
    CHECK(candidate(s, "米") == 0);
    CHECK(candidate(s, "你") == -1);
}

void a_letter_replaces_the_last_lock(MsimeSession *s) {
    clear(s, "64");
    choose(s, "mi");
    choose(s, "N");
    CHECK_TEXT(spelled(s), "n4");
    CHECK(candidate(s, "你") >= 0);
    CHECK(candidate(s, "米") == -1);
}

void emptying_the_composition_ends_the_single_filter(MsimeSession *s) {
    clear(s, "64");
    CHECK(msime_show_single_characters(s, 1) == 1);
    msime_backspace(s);
    msime_backspace(s);
    CHECK(msime_composing(s) == 0);
    type(s, "64426");
    CHECK(candidate(s, "你好") >= 0);

    clear(s, "64");
    CHECK(msime_show_single_characters(s, 1) == 1);
    CHECK(msime_grid_move_caret(s, 0) == 1);
    CHECK(msime_grid_delete_next(s) == 1);
    CHECK(msime_grid_delete_next(s) == 1);
    CHECK(msime_composing(s) == 0);
    type(s, "64426");
    CHECK(candidate(s, "你好") >= 0);
}

size_t pick(std::mt19937 &random, size_t bound) {
    return std::uniform_int_distribution<size_t>(0, bound - 1)(random);
}

std::string listed(MsimeSession *s) {
    std::string all = spelled(s);
    for (int i = 0; i < msime_candidate_count(s); ++i) all += std::string("|") + msime_candidate_text(s, i);
    return all;
}

void what_is_left_after_a_partial_commit_reads_like_fresh_typing(MsimeSession *s) {
    clear(s, "64426644266442664426");
    select_text(s, "你好");
    const std::string left = listed(s);
    clear(s, "644266442664426");
    CHECK_TEXT(listed(s), left);
}

void one_random_step(MsimeSession *s, std::mt19937 &random) {
    static const std::string keys = "23456789'";
    const size_t step = pick(random, 10);
    if (step < 4) {
        const char key = keys[pick(random, keys.size())];
        type(s, std::string(1, pick(random, 2) ? key : "64426"[pick(random, 5)]));
    } else if (step == 4) {
        msime_backspace(s);
    } else if (step == 5) {
        msime_grid_delete_next(s);
    } else if (step == 6) {
        msime_grid_move_caret(s, static_cast<int>(pick(random, 12)));
    } else if (step == 7) {
        const int count = msime_candidate_count(s);
        if (count > 0) msime_select(s, static_cast<int>(pick(random, static_cast<size_t>(count))));
    } else if (step == 8) {
        const int count = msime_grid_choice_count(s);
        if (count > 0) msime_grid_choose(s, static_cast<int>(pick(random, static_cast<size_t>(count))));
    } else {
        msime_show_single_characters(s, static_cast<int>(pick(random, 2)));
    }
}

void any_interleaving_keeps_the_caret_inside(MsimeSession *s) {
    for (unsigned seed = 1; seed <= 400; ++seed) {
        std::mt19937 random(seed);
        msime_clear(s);
        std::string trail;
        for (int i = 0; i < 80; ++i) {
            one_random_step(s, random);
            const std::string now = spelled(s);
            const int caret = msime_grid_caret(s);
            const bool inside = caret >= 0 && (!msime_composing(s) || msime_grid_move_caret(s, caret) == 1);
            const bool doubled = now.find("''") != std::string::npos;
            const bool idle = msime_composing(s) || (caret == 0 && now.empty());
            if (inside && !doubled && idle) continue;
            std::printf("FAIL seed %u step %d: caret %d spelled \"%s\"\n", seed, i, caret, now.c_str());
            ++g_failures;
            return;
        }
    }
}

} // namespace

int main() {
    grid_fixture::Session session("grid_composition", words());
    MsimeSession *s = session.s;
    partial_commit_returns_the_caret_to_the_end(s);
    what_is_left_after_a_partial_commit_reads_like_fresh_typing(s);
    undoing_a_padded_lock_keeps_the_later_cut(s);
    undoing_a_lock_never_doubles_a_cut(s);
    rechoosing_a_padded_lock_after_a_partial_commit_drops_its_padding(s);
    deleting_the_only_code_between_cuts_keeps_one_cut(s);
    a_stray_key_does_not_break_a_lock(s);
    a_letter_replaces_the_last_lock(s);
    emptying_the_composition_ends_the_single_filter(s);
    any_interleaving_keeps_the_caret_inside(s);
    return report();
}
