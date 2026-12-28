#include "grid_fixture.h"

#include "msime/capi/nine_key.h"

#include <cstdio>
#include <vector>

using grid_fixture::list;
using grid_fixture::type;
using grid_fixture::typed;

static std::vector<std::string> choices(MsimeSession *s) {
    std::vector<std::string> out;
    for (int i = 0; i < msime_grid_choice_count(s); ++i) out.emplace_back(msime_grid_choice_text(s, i));
    return out;
}

static std::string whole(MsimeSession *s) {
    std::string out;
    const int length = static_cast<int>(std::string(msime_raw(s)).size());
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (msime_candidate_consumed(s, i) != length) continue;
        if (!out.empty()) out += " | ";
        out += msime_candidate_text(s, i);
    }
    return out;
}

static void helpcode_narrows_and_sorts() {
    const std::string table = "grid_filter_helpcode.txt";
    std::FILE *file = std::fopen(table.c_str(), "wb");
    CHECK(file != nullptr);
    if (!file) return;
    std::fputs("你=ab\n拟=cd\n逆=ea\n好=ef\n号=gh\n", file);
    std::fclose(file);

    grid_fixture::Session session("grid_filter_c", grid_fixture::words_c());
    MsimeSession *s = session.s;
    CHECK(msime_set_helpcode(s, table.c_str()) == 1);
    msime_set_grid(s, 1);
    CHECK(msime_set_option_by_key(s, "general.cn_en_mixed_input", 0) == 1);
    msime_set_option_by_key(s, "association.sentence_wordlattice", 0);

    msime_clear(s);
    type(s, "bugao");
    CHECK(msime_input_letter(s, '|') == 0);
    CHECK(msime_set_option_by_key(s, "android.grid_helpcode", 1) == 1);
    CHECK(msime_set_option_by_key(s, "helpcode.quanpin_helpcode", 1) == 1);
    CHECK(msime_input_letter(s, '|') == 1);
    CHECK_TEXT(std::string(msime_preedit(s)), "ni'hao|");
    CHECK_TEXT(whole(s), "你好 | 拟好 | 逆好");

    type(s, "ae");
    CHECK_TEXT(std::string(msime_preedit(s)), "ni'hao|[AS][ER]");
    CHECK(choices(s) == std::vector<std::string>({"AE", "AR", "SE", "SR"}));
    CHECK_TEXT(list(s, 1), "你好");
    CHECK_TEXT(std::string(msime_grid_choose(s, 0)), "");
    CHECK_TEXT(std::string(msime_preedit(s)), "ni'hao|AE");
    CHECK_TEXT(whole(s), "你好");
    CHECK(choices(s).empty());

    msime_backspace(s);
    msime_backspace(s);
    type(s, "e");
    CHECK_TEXT(whole(s), "逆好 | 你好 | 拟好");
    CHECK(msime_set_option_by_key(s, "android.quanpin_helpcode_strict", 1) == 1);
    msime_backspace(s);
    type(s, "e");
    CHECK_TEXT(whole(s), "你好 | 拟好 | 逆好");
    msime_backspace(s);
    type(s, "A");
    CHECK_TEXT(whole(s), "你好");
    CHECK_TEXT(std::string(msime_candidate_source(s, 0)), "gridfiltered");
    CHECK(msime_pin_candidate(s, "你好") == 0);

    msime_backspace(s);
    type(s, "Ea");
    CHECK(whole(s).empty());
    CHECK_TEXT(list(s), "逆");

    type(s, "a");
    CHECK_TEXT(std::string(msime_preedit(s)), "ni'hao|E[AS]");
    msime_backspace(s);
    msime_backspace(s);
    msime_backspace(s);
    CHECK_TEXT(std::string(msime_preedit(s)), "ni'hao");
    CHECK_TEXT(std::string(msime_raw(s)), "bugao");

    msime_set_grid(s, 2);
    msime_clear(s);
    type(s, msime::grid_encode(msime::KeyGrid::EighteenKey, "nihao"));
    msime_input_letter(s, '|');
    type(s, "aw");
    CHECK_TEXT(std::string(msime_preedit(s)), "ni'hao|A[WE]");
    CHECK(choices(s) == std::vector<std::string>({"AW", "AE"}));
    std::remove(table.c_str());
}

static void single_characters_only() {
    grid_fixture::Session session("grid_filter_single", grid_fixture::words_a());
    MsimeSession *s = session.s;

    typed(s, "64426");
    CHECK(msime_grid_single_characters(s, 1) == 1);
    CHECK_TEXT(list(s), "你 | 米");
    typed(s, "64426");
    CHECK_TEXT(list(s, 1), "你好");

    CHECK(msime_grid_single_characters(s, 1) == 1);
    CHECK(msime_grid_single_characters(s, 0) == 1);
    CHECK_TEXT(list(s), "你好 | 米好 | 你 | 米 | ogham");

    typed(s, "6464426");
    CHECK(msime_grid_single_characters(s, 1) == 1);
    CHECK_TEXT(std::string(msime_select(s, 0)), "");
    CHECK_TEXT(std::string(msime_picked_text(s)), "你");
    CHECK(msime_composing(s) == 1);
    CHECK_TEXT(list(s), "你 | 米");
    CHECK_TEXT(std::string(msime_select(s, 0)), "");
    CHECK_TEXT(std::string(msime_select(s, 0)), "你你好");
    CHECK(msime_composing(s) == 0);
    CHECK_TEXT(typed(s, "64426"), "你好 | 米好 | 你 | 米 | ogham");
}

int main() {
    helpcode_narrows_and_sorts();
    single_characters_only();
    return report();
}
