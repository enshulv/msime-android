#include "grid_fixture.h"

#include "msime/capi/nine_key.h"

#include <algorithm>
#include <set>
#include <vector>

namespace {

using grid_fixture::type;
using grid_fixture::Words;

constexpr int kQuanpin = 0;
constexpr int kShuangpin = 1;
constexpr int kNineKey = 2;
constexpr int kWubi = 3;
constexpr int kZhuyin = 4;

constexpr int kFixAction = 2;
constexpr int kRareCharacters = 120;

std::string utf8_of(char32_t point) {
    std::string out;
    out += static_cast<char>(0xE0 | (point >> 12));
    out += static_cast<char>(0x80 | ((point >> 6) & 0x3F));
    out += static_cast<char>(0x80 | (point & 0x3F));
    return out;
}

Words words() {
    Words out{{{"ni", "你", 900},
               {"ni", "拟", 80},
               {"ni", "逆", 60},
               {"ni'hao", "你好", 1000},
               {"ni'men", "你们", 900},
               {"hao", "好", 900},
               {"hao", "号", 80},
               {"men", "们", 900},
               {"men", "门", 500},
               {"wo", "我", 900},
               {"mi", "米", 500},
               {"na", "那", 700},
               {"xi", "西", 700},
               {"xi", "系", 300},
               {"xian", "先", 800},
               {"xi'an", "西安", 900},
               {"zi", "字", 800},
               {"zhi", "之", 5000},
               {"yi'yang", "一样", 900}},
              {}};
    for (int i = 0; i < kRareCharacters; ++i) {
        out.pinyin.push_back({"yi", utf8_of(static_cast<char32_t>(0x4E00 + i)), 1000 - i});
    }
    return out;
}

struct Typing : grid_fixture::Session {
    Typing(const std::string &name, int scheme) : grid_fixture::Session("single_" + name, words()) {
        msime_set_scheme(s, scheme);
    }

    void line(const std::string &keys) {
        msime_clear(s);
        type(s, keys);
    }

    std::string listed() const { return join_candidates(s, 16); }
};

void every_character_of_the_first_syllable_by_commonness() {
    Typing t("quanpin", kQuanpin);
    t.line("nihao");
    const std::string whole = join_candidates(t.s, 200);
    CHECK(msime_offers_single_characters(t.s) == 1);
    CHECK(msime_shows_single_characters(t.s) == 0);
    CHECK(msime_show_single_characters(t.s, 1) == 1);
    CHECK(msime_shows_single_characters(t.s) == 1);
    CHECK_TEXT(t.listed(), "你 | 拟 | 逆");
    CHECK(msime_candidate_consumed(t.s, 0) == 2);
    CHECK((msime_candidate_actions(t.s, 1) & kFixAction) == 0);
    CHECK(msime_fix_candidate(t.s, "拟", 1) == 0);
    CHECK(msime_show_single_characters(t.s, 0) == 1);
    CHECK_TEXT(join_candidates(t.s, 200), whole);

    t.line("yiyang");
    CHECK(msime_show_single_characters(t.s, 1) == 1);
    CHECK(msime_candidate_count(t.s) == kRareCharacters);
    CHECK_TEXT(std::string(msime_candidate_text(t.s, kRareCharacters - 1)),
               utf8_of(static_cast<char32_t>(0x4E00 + kRareCharacters - 1)));
}

void picking_moves_to_the_next_syllable_and_the_last_pick_commits() {
    Typing t("pick", kQuanpin);
    t.line("nihao");
    const std::string spelled = msime_preedit(t.s);
    msime_show_single_characters(t.s, 1);
    CHECK_TEXT(std::string(msime_preedit(t.s)), spelled);
    CHECK_TEXT(std::string(msime_select(t.s, 1)), "");
    CHECK_TEXT(std::string(msime_picked_text(t.s)), "拟");
    CHECK_TEXT(t.listed(), "好 | 号");
    CHECK_TEXT(std::string(msime_select(t.s, 1)), "拟号");
    CHECK(msime_composing(t.s) == 0);

    t.line("nihao");
    CHECK(has_candidate(t.s, "拟号"));
}

void backspace_takes_a_pick_back_and_stays_on_characters() {
    Typing t("undo", kQuanpin);
    t.line("nihao");
    msime_show_single_characters(t.s, 1);
    msime_select(t.s, 1);
    CHECK(msime_backspace(t.s) == 1);
    CHECK_TEXT(std::string(msime_picked_text(t.s)), "");
    CHECK_TEXT(t.listed(), "你 | 拟 | 逆");
}

void space_after_picks_finishes_the_line_as_the_whole_list_would() {
    Typing t("space", kQuanpin);
    t.line("nihaonimen");
    msime_show_single_characters(t.s, 1);
    msime_select(t.s, 1);
    CHECK_TEXT(std::string(msime_space(t.s)), "拟好你们");
    CHECK(msime_composing(t.s) == 0);
}

void the_shown_split_and_fuzzy_rules_decide_the_syllable() {
    Typing t("split", kQuanpin);
    t.line("xi'an");
    msime_show_single_characters(t.s, 1);
    CHECK_TEXT(t.listed(), "西 | 系");
    CHECK(msime_candidate_consumed(t.s, 0) == 3);

    t.line("zi");
    msime_show_single_characters(t.s, 1);
    CHECK_TEXT(t.listed(), "字");

    msime_set_fuzzy(t.s, 1u);
    t.line("zi");
    msime_show_single_characters(t.s, 1);
    CHECK_TEXT(t.listed(), "之 | 字");
    msime_set_fuzzy(t.s, 0);

    t.line("nh");
    msime_show_single_characters(t.s, 1);
    CHECK_TEXT(t.listed(), "你 | 那 | 拟 | 逆");
    CHECK(msime_candidate_consumed(t.s, 0) == 1);
}

void shuangpin_reads_the_first_two_keys() {
    Typing t("shuangpin", kShuangpin);
    t.line("nihc");
    CHECK(msime_offers_single_characters(t.s) == 1);
    msime_show_single_characters(t.s, 1);
    CHECK_TEXT(t.listed(), "你 | 拟 | 逆");
    CHECK(msime_candidate_consumed(t.s, 0) == 2);
    msime_select(t.s, 0);
    CHECK_TEXT(t.listed(), "好 | 号");
}

void nine_keys_follow_the_chosen_reading() {
    Typing t("ninekey", kNineKey);
    t.line("64426");
    const std::string spelled = msime_preedit(t.s);
    msime_show_single_characters(t.s, 1);
    CHECK_TEXT(std::string(msime_preedit(t.s)), spelled);
    CHECK_TEXT(t.listed(), "你 | 拟 | 逆");
    CHECK(msime_candidate_consumed(t.s, 0) == 2);

    int mi = -1;
    for (int i = 0; i < msime_grid_choice_count(t.s); ++i) {
        if (std::string(msime_grid_choice_text(t.s, i)) == "mi") mi = i;
    }
    CHECK(mi >= 0);
    msime_grid_choose(t.s, mi);
    CHECK_TEXT(t.listed(), "米");
}

void offered_only_where_the_line_reads_as_pinyin() {
    Typing t("offered", kQuanpin);
    CHECK(msime_offers_single_characters(t.s) == 0);
    CHECK(msime_show_single_characters(t.s, 1) == 0);
    t.line("ni");
    CHECK(msime_offers_single_characters(t.s) == 1);
    msime_set_mode(t.s, 1);
    t.line("ni");
    CHECK(msime_offers_single_characters(t.s) == 0);
    msime_set_mode(t.s, 0);
    for (int scheme : {kWubi, kZhuyin}) {
        msime_set_scheme(t.s, scheme);
        t.line("su");
        CHECK(msime_offers_single_characters(t.s) == 0);
    }
}

void a_new_line_lists_everything_again() {
    Typing t("reset", kQuanpin);
    t.line("nihao");
    msime_show_single_characters(t.s, 1);
    t.line("nihao");
    CHECK(std::string(msime_candidate_text(t.s, 0)) == "你好");
}

void a_character_picked_often_moves_up() {
    Typing t("learning", kQuanpin);
    for (int i = 0; i < 8; ++i) {
        t.line("ni");
        msime_show_single_characters(t.s, 1);
        for (int at = 0; at < msime_candidate_count(t.s); ++at) {
            if (std::string(msime_candidate_text(t.s, at)) != "逆") continue;
            msime_select(t.s, at);
            break;
        }
    }
    t.line("ni");
    msime_show_single_characters(t.s, 1);
    CHECK(std::string(msime_candidate_text(t.s, 2)) != "逆");
}

std::vector<std::string> all_listed(MsimeSession *s) {
    std::vector<std::string> out;
    for (int i = 0; i < msime_candidate_count(s); ++i) out.emplace_back(msime_candidate_text(s, i));
    return out;
}

void the_expanded_list_holds_every_character_the_single_list_holds() {
    const struct {
        const char *name;
        int scheme;
        const char *keys;
        const char *rest;
    } lines[] = {{"sentence", kQuanpin, "yiyang", "yang"},
                 {"syllable", kQuanpin, "yi", ""},
                 {"pairs", kShuangpin, "yiyi", "yi"},
                 {"digits", kNineKey, "949264", "9264"}};
    for (const auto &line : lines) {
        Typing t(std::string("superset_") + line.name, line.scheme);
        t.line(line.keys);
        const std::vector<std::string> before = all_listed(t.s);
        CHECK(msime_append_characters(t.s, 1) == 1);
        const std::vector<std::string> whole = all_listed(t.s);
        CHECK(whole.size() >= before.size());
        CHECK(std::equal(before.begin(), before.end(), whole.begin()));
        CHECK(std::set<std::string>(whole.begin(), whole.end()).size() == whole.size());

        CHECK(msime_show_single_characters(t.s, 1) == 1);
        const std::vector<std::string> singles = all_listed(t.s);
        CHECK(singles.size() == static_cast<size_t>(kRareCharacters));
        CHECK(std::all_of(singles.begin(), singles.end(), [&](const std::string &character) {
            return std::find(whole.begin(), whole.end(), character) != whole.end();
        }));
        CHECK(msime_show_single_characters(t.s, 0) == 1);
        CHECK(all_listed(t.s) == whole);

        const std::string last = whole.back();
        msime_select(t.s, static_cast<int>(whole.size()) - 1);
        if (*line.rest) {
            CHECK_TEXT(std::string(msime_picked_text(t.s)), last);
            CHECK_TEXT(std::string(msime_raw(t.s)), line.rest);
        } else {
            CHECK(msime_composing(t.s) == 0);
        }

        t.line(line.keys);
        CHECK(all_listed(t.s).size() == before.size());
    }
}

void pick_text(MsimeSession *s, const std::string &text) {
    for (int at = 0; at < msime_candidate_count(s); ++at) {
        if (text != msime_candidate_text(s, at)) continue;
        msime_select(s, at);
        return;
    }
    CHECK(false);
}

void delete_gives(MsimeSession *s, const std::string &picked, const std::string &rest) {
    CHECK(msime_backspace(s) == 1);
    CHECK_TEXT(std::string(msime_picked_text(s)), picked);
    CHECK_TEXT(std::string(msime_raw(s)), rest);
}

void delete_takes_only_the_latest_pick_then_letters_then_earlier_picks() {
    Typing t("delete", kQuanpin);
    t.line("nihaonimen");
    msime_show_single_characters(t.s, 1);
    pick_text(t.s, "拟");
    pick_text(t.s, "号");
    delete_gives(t.s, "拟", "haonimen");
    for (const char *rest : {"haonime", "haonim", "haoni", "haon", "hao", "ha", "h", ""}) delete_gives(t.s, "拟", rest);
    CHECK(msime_composing(t.s) == 1);
    CHECK(msime_candidate_count(t.s) == 0);
    delete_gives(t.s, "", "ni");
    delete_gives(t.s, "", "n");
    delete_gives(t.s, "", "");
    CHECK(msime_composing(t.s) == 0);
}

void a_pick_after_deleting_is_the_one_the_next_delete_takes() {
    Typing t("repick", kQuanpin);
    t.line("nihaonimen");
    msime_show_single_characters(t.s, 1);
    pick_text(t.s, "拟");
    pick_text(t.s, "号");
    delete_gives(t.s, "拟", "haonimen");
    delete_gives(t.s, "拟", "haonime");
    pick_text(t.s, "好");
    delete_gives(t.s, "拟", "haonime");
    delete_gives(t.s, "拟", "haonim");
}

void a_word_pick_follows_the_same_delete_rule_and_the_kept_picks_commit() {
    Typing t("word", kQuanpin);
    t.line("nihaonimen");
    pick_text(t.s, "你好");
    delete_gives(t.s, "", "nihaonimen");
    pick_text(t.s, "你好");
    pick_text(t.s, "你");
    delete_gives(t.s, "你好", "nimen");
    for (const char *rest : {"nime", "nim", "ni", "n", ""}) delete_gives(t.s, "你好", rest);
    CHECK_TEXT(std::string(msime_space(t.s)), "你好");
    CHECK(msime_composing(t.s) == 0);

    t.line("nihao");
    msime_show_single_characters(t.s, 1);
    pick_text(t.s, "拟");
    delete_gives(t.s, "", "nihao");
    pick_text(t.s, "拟");
    type(t.s, "n");
    delete_gives(t.s, "拟", "hao");
}

void double_pinyin_and_nine_keys_delete_the_same_way() {
    Typing pairs("delete_pairs", kShuangpin);
    pairs.line("nihcni");
    msime_show_single_characters(pairs.s, 1);
    pick_text(pairs.s, "拟");
    pick_text(pairs.s, "号");
    delete_gives(pairs.s, "拟", "hcni");
    for (const char *rest : {"hcn", "hc", "h", ""}) delete_gives(pairs.s, "拟", rest);
    delete_gives(pairs.s, "", "ni");

    Typing grid("delete_grid", kNineKey);
    grid.line("6442664");
    msime_show_single_characters(grid.s, 1);
    pick_text(grid.s, "拟");
    pick_text(grid.s, "号");
    delete_gives(grid.s, "拟", "42664");
    for (const char *rest : {"4266", "426", "42", "4", ""}) delete_gives(grid.s, "拟", rest);
    CHECK(msime_composing(grid.s) == 1);
    delete_gives(grid.s, "", "64");
}

} // namespace

int main() {
    every_character_of_the_first_syllable_by_commonness();
    picking_moves_to_the_next_syllable_and_the_last_pick_commits();
    backspace_takes_a_pick_back_and_stays_on_characters();
    space_after_picks_finishes_the_line_as_the_whole_list_would();
    the_shown_split_and_fuzzy_rules_decide_the_syllable();
    shuangpin_reads_the_first_two_keys();
    nine_keys_follow_the_chosen_reading();
    offered_only_where_the_line_reads_as_pinyin();
    a_new_line_lists_everything_again();
    a_character_picked_often_moves_up();
    delete_takes_only_the_latest_pick_then_letters_then_earlier_picks();
    a_pick_after_deleting_is_the_one_the_next_delete_takes();
    a_word_pick_follows_the_same_delete_rule_and_the_kept_picks_commit();
    double_pinyin_and_nine_keys_delete_the_same_way();
    the_expanded_list_holds_every_character_the_single_list_holds();
    return report();
}
