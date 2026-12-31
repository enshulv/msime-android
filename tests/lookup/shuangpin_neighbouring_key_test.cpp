#include "grid_fixture.h"

#include "msime/capi/correction.h"
#include "msime/capi/helpcode.h"

#include <filesystem>
#include <map>
#include <vector>

using grid_fixture::list;

namespace {

const std::string kDirectory = "shuangpin_neighbouring_key/";
const std::string kRight = "womfxihr";
const std::string kStruckH = "womfxijr";
const std::map<size_t, std::pair<char, int>> kBesideH = {{6, {'h', 60}}};

grid_fixture::Words words() {
    grid_fixture::Words out{{{"wo", "我", 90000},
                             {"men", "们", 5000},
                             {"wo'men", "我们", 100000},
                             {"xi", "西", 3000},
                             {"juan", "卷", 100},
                             {"huan", "换", 2000},
                             {"xi'huan", "喜欢", 50000}},
                            {}};
    return out;
}

std::string touched(MsimeSession *s, const std::string &keys, const std::map<size_t, std::pair<char, int>> &presses) {
    msime_clear(s);
    for (size_t at = 0; at < keys.size(); ++at) {
        const auto found = presses.find(at);
        if (found != presses.end()) msime_land_next_letter(s, found->second.first, found->second.second);
        msime_input_letter(s, keys[at]);
    }
    return list(s);
}

std::string first(MsimeSession *s) {
    return msime_candidate_count(s) > 0 ? msime_candidate_text(s, 0) : "";
}

void a_press_beside_the_key_gives_the_meant_sentence(MsimeSession *s) {
    for (const int scheme : {0, 1, 3}) {
        msime_set_shuangpin(s, scheme);
        touched(s, kStruckH, kBesideH);
        CHECK_TEXT(first(s), "我们喜欢");
        CHECK_TEXT(std::string(msime_raw(s)), kStruckH);
    }
    msime_set_shuangpin(s, 0);
}

void the_shown_spelling_follows_the_keys_pressed(MsimeSession *s) {
    std::vector<std::string> plain;
    msime_clear(s);
    for (const char key : kStruckH + "wo") {
        msime_input_letter(s, key);
        plain.push_back(std::string(msime_preedit(s)) + " / " + msime_preedit_full(s));
    }
    msime_clear(s);
    for (size_t at = 0; at < plain.size(); ++at) {
        if (at == 6) msime_land_next_letter(s, 'h', 60);
        msime_input_letter(s, (kStruckH + "wo")[at]);
        CHECK_TEXT(std::string(msime_preedit(s)) + " / " + msime_preedit_full(s), plain[at]);
        if (at + 1 == kStruckH.size()) CHECK_TEXT(first(s), "我们喜欢");
    }
}

grid_fixture::Words opened_words() {
    return {{{"wo", "我", 90000},
             {"wo'men", "我们", 100000},
             {"kao", "考", 100},
             {"xin", "心", 100},
             {"kao'xin", "考心", 1},
             {"kai'xin", "开心", 2000000000},
             {"xi", "西", 3000},
             {"juan", "卷", 100},
             {"xi'huan", "喜欢", 50000}},
            {}};
}

void each_layout_is_mended_by_the_keys_it_has_now() {
    const std::string struck = "womfkkxn";
    const std::map<size_t, std::pair<char, int>> beside = {{5, {'l', 60}}};
    for (const std::string layout : {"ziranma", "custom/ziranma"}) {
        grid_fixture::Session session(kDirectory + "layout_" + std::to_string(layout.size()), opened_words());
        MsimeSession *s = session.s;
        msime_set_scheme(s, 1);
        touched(s, kStruckH, kBesideH);
        CHECK_TEXT(first(s), "我们喜欢");
        if (layout == "ziranma") {
            msime_set_shuangpin(s, 1);
        } else {
            const std::string text = msime_shuangpin_layout_template(s, 1);
            CHECK(msime_load_shuangpin_layout(s, layout.c_str(), text.c_str()) == 0);
            CHECK(msime_set_option_text_by_key(s, "android.shuangpin_custom", layout.c_str()) == 1);
        }
        touched(s, struck, beside);
        CHECK_TEXT(first(s), "我们开心");
    }
}

grid_fixture::Words named_words() {
    return {{{"shen", "神", 100}, {"hen", "很", 2000000000}, {"hao'xiao", "好笑", 2000000000}}, {}};
}

void a_learned_name_is_not_mended() {
    grid_fixture::Session session(kDirectory + "name", named_words());
    MsimeSession *s = session.s;
    msime_set_scheme(s, 1);
    const std::map<size_t, std::pair<char, int>> beside = {{0, {'h', 60}}};
    touched(s, "ufhcxn", beside);
    CHECK_TEXT(first(s), "很好笑");
    msime_user_add_word(s, "shen'hao'xiao", "沈昊骁");
    const std::string offered = touched(s, "ufhcxn", beside);
    CHECK_TEXT(first(s), "沈昊骁");
    CHECK(offered.find("很好笑") == std::string::npos);
}

void a_sentence_somewhat_less_likely_than_the_mended_one_stays_first() {
    grid_fixture::Words held = words();
    held.pinyin.push_back({"xi'juan", "喜卷", 80});
    grid_fixture::Session session(kDirectory + "close", held);
    msime_set_scheme(session.s, 1);
    const std::string plain = touched(session.s, kStruckH, {});
    CHECK_TEXT(touched(session.s, kStruckH, kBesideH), plain);
}

void a_custom_layout_is_mended_by_its_own_keys(MsimeSession *s) {
    const std::string text = msime_shuangpin_layout_template(s, 0);
    CHECK(msime_load_shuangpin_layout(s, "custom/mine", text.c_str()) == 0);
    CHECK(msime_set_option_text_by_key(s, "android.shuangpin_custom", "custom/mine") == 1);
    touched(s, kStruckH, kBesideH);
    CHECK_TEXT(first(s), "我们喜欢");
    CHECK(msime_set_option_text_by_key(s, "android.shuangpin_custom", "") == 1);
}

void a_pair_that_spells_nothing_is_left_alone_with_nothing_to_compare(MsimeSession *s) {
    const std::string plain = touched(s, "wpmfxihr", {});
    CHECK_TEXT(touched(s, "wpmfxihr", {{1, {'o', 60}}}), plain);
}

void a_pair_that_spells_nothing_is_mended_over_the_initials_it_reads_as() {
    grid_fixture::Words held = words();
    for (const auto &[key, text] :
         {std::pair{"pa", "怕"}, std::pair{"fa", "发"}, std::pair{"chi", "吃"}, std::pair{"ri", "日"}}) {
        held.pinyin.push_back({key, text, 1});
    }
    grid_fixture::Session session(kDirectory + "initials", held);
    msime_set_scheme(session.s, 1);
    touched(session.s, "wpmfxihr", {{1, {'o', 60}}});
    CHECK_TEXT(first(session.s), "我们喜欢");
}

void without_evidence_the_list_is_as_before(MsimeSession *s) {
    const std::string plain = touched(s, kStruckH, {});
    CHECK(plain.find("我们喜欢") == std::string::npos);
    CHECK_TEXT(touched(s, kStruckH, {{6, {'h', 2}}}), plain);
    CHECK_TEXT(touched(s, kStruckH, {{6, {'k', 60}}}), plain);
    CHECK(msime_set_option_by_key(s, "quanpin.autocorrect_neighbor", 0) == 1);
    CHECK_TEXT(touched(s, kStruckH, kBesideH), plain);
    CHECK(msime_set_option_by_key(s, "quanpin.autocorrect_neighbor", 1) == 1);
}

void an_unfinished_syllable_is_left_alone(MsimeSession *s) {
    const std::string plain = touched(s, kStruckH + "w", {});
    CHECK_TEXT(touched(s, kStruckH + "w", kBesideH), plain);
}

void right_keys_keep_their_sentence(MsimeSession *s) {
    const std::string plain = touched(s, kRight, {});
    CHECK_TEXT(touched(s, kRight, {{6, {'j', 60}}}), plain);
}

void a_picked_part_stays_picked(MsimeSession *s) {
    touched(s, kStruckH, kBesideH);
    int at = -1;
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (std::string(msime_candidate_text(s, i)) == "我们") at = i;
    }
    CHECK(at >= 0);
    msime_select(s, at);
    CHECK_TEXT(std::string(msime_raw(s)), "xijr");
    CHECK_TEXT(first(s), "喜欢");
}

void choosing_it_learns_the_meant_reading() {
    grid_fixture::Session session(kDirectory + "learned", words());
    MsimeSession *s = session.s;
    msime_set_scheme(s, 1);
    const std::string before = touched(s, kStruckH, {});
    touched(s, kStruckH, kBesideH);
    CHECK_TEXT(std::string(msime_select(s, 0)), "我们喜欢");
    CHECK_TEXT(touched(s, kStruckH, {}), before);
    touched(s, kRight, {});
    CHECK_TEXT(first(s), "我们喜欢");
    CHECK_TEXT(std::string(msime_candidate_source(s, 0)), "user");
}

} // namespace

int main() {
    std::filesystem::create_directories(kDirectory);
    {
        grid_fixture::Session session(kDirectory + "main", words());
        MsimeSession *s = session.s;
        msime_set_scheme(s, 1);
        a_press_beside_the_key_gives_the_meant_sentence(s);
        the_shown_spelling_follows_the_keys_pressed(s);
        a_custom_layout_is_mended_by_its_own_keys(s);
        a_pair_that_spells_nothing_is_left_alone_with_nothing_to_compare(s);
        without_evidence_the_list_is_as_before(s);
        an_unfinished_syllable_is_left_alone(s);
        right_keys_keep_their_sentence(s);
        a_picked_part_stays_picked(s);
    }
    a_pair_that_spells_nothing_is_mended_over_the_initials_it_reads_as();
    each_layout_is_mended_by_the_keys_it_has_now();
    a_learned_name_is_not_mended();
    a_sentence_somewhat_less_likely_than_the_mended_one_stays_first();
    choosing_it_learns_the_meant_reading();
    return report();
}
