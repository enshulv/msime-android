#include "grid_fixture.h"

#include "msime/capi/correction.h"
#include "msime/capi/nine_key.h"

#include <filesystem>
#include <map>

using grid_fixture::list;
using grid_fixture::typed;

namespace {

const std::string kDirectory = "grid_neighbouring_key/";
const std::string kWomenXihuan = "96636944826";
constexpr int kNear = 60;
constexpr int kCentred = 2;

grid_fixture::Words words(bool with_listed = false) {
    grid_fixture::Words out{{{"wo", "我", 90000},
                             {"men", "们", 5000},
                             {"wo'men", "我们", 100000},
                             {"xi", "西", 3000},
                             {"juan", "卷", 100},
                             {"kuan", "宽", 90},
                             {"luan", "乱", 80},
                             {"huan", "换", 2000},
                             {"xi'huan", "喜欢", 50000},
                             {"to", "头", 10},
                             {"man", "慢", 10}},
                            {}};
    if (with_listed) out.pinyin.push_back({"xi'juan", "喜卷", 50000});
    return out;
}

struct Press {
    size_t at;
    char near;
    int odds;
};

std::string touched(MsimeSession *s, const std::string &keys, const std::map<size_t, std::pair<char, int>> &presses) {
    msime_clear(s);
    for (size_t at = 0; at < keys.size(); ++at) {
        const auto found = presses.find(at);
        if (found != presses.end()) msime_land_next_letter(s, found->second.first, found->second.second);
        if (keys[at] >= '0' && keys[at] <= '9') {
            msime_input_digit(s, keys[at]);
        } else {
            msime_input_letter(s, keys[at]);
        }
    }
    return list(s);
}

std::string first(MsimeSession *s) {
    return msime_candidate_count(s) > 0 ? msime_candidate_text(s, 0) : "";
}

const std::string kStruckH = "96636945826";
const std::map<size_t, std::pair<char, int>> kBesideH = {{7, {'4', kNear}}};

void a_press_beside_the_key_gives_the_meant_sentence(MsimeSession *s) {
    touched(s, kStruckH, kBesideH);
    CHECK_TEXT(first(s), "我们喜欢");
    CHECK_TEXT(std::string(msime_preedit(s)), "wo'men'xi'huan");
    CHECK_TEXT(std::string(msime_raw(s)), kStruckH);
}

void without_evidence_the_list_is_as_before(MsimeSession *s) {
    const std::string plain = typed(s, kStruckH);
    CHECK(plain.find("我们喜欢") == std::string::npos);
    CHECK_TEXT(touched(s, kStruckH, {{7, {'4', kCentred}}}), plain);
    CHECK_TEXT(touched(s, kStruckH, {{7, {'8', kNear}}}), plain);
    CHECK(msime_set_option_by_key(s, "quanpin.autocorrect_neighbor", 0) == 1);
    CHECK_TEXT(touched(s, kStruckH, kBesideH), plain);
    CHECK(msime_set_option_by_key(s, "quanpin.autocorrect_neighbor", 1) == 1);
}

void a_word_the_typed_keys_spell_stays_first() {
    grid_fixture::Session session(kDirectory + "spelled", words(true));
    touched(session.s, kStruckH, kBesideH);
    CHECK_TEXT(first(session.s), "我们喜卷");
}

void a_whole_dictionary_word_as_typed_is_not_mended() {
    grid_fixture::Words held = words();
    for (auto &word : held.pinyin) {
        if (word.text == "我们" || word.text == "喜欢") word.weight = 2000000000;
    }
    held.pinyin.push_back({"wo'men'xi'juan", "我们细卷", 1});
    grid_fixture::Session session(kDirectory + "whole", held);
    const std::string offered = touched(session.s, kStruckH, kBesideH);
    CHECK_TEXT(first(session.s), "我们细卷");
    CHECK(offered.find("我们喜欢") == std::string::npos);
}

void a_sentence_nearly_as_likely_as_the_mended_one_stays_first() {
    grid_fixture::Words held = words();
    held.pinyin.push_back({"xi'juan", "喜卷", 30000});
    grid_fixture::Session session(kDirectory + "close", held);
    touched(session.s, kStruckH, kBesideH);
    CHECK_TEXT(first(session.s), "我们喜卷");
}

grid_fixture::Words mixed_words(int as_spelled, int corrected) {
    return {{{"wo", "我", 20000}, {"kan", "看", as_spelled}, {"an", "安", corrected}}, {}};
}

void mixed_spelling_on_the_screen_is_compared_too() {
    const std::string keys = "9526526";
    const std::map<size_t, std::pair<char, int>> beside = {{1, {'6', kNear}}};
    {
        grid_fixture::Session session(kDirectory + "mixed_common", mixed_words(900000, 100));
        const std::string plain = typed(session.s, keys);
        CHECK_TEXT(first(session.s), "我看看");
        CHECK_TEXT(touched(session.s, keys, beside), plain);
    }
    grid_fixture::Session session(kDirectory + "mixed_rare", mixed_words(100, 900000));
    typed(session.s, keys);
    CHECK_TEXT(first(session.s), "我看看");
    touched(session.s, keys, beside);
    CHECK_TEXT(first(session.s), "我安看");
}

void with_nothing_on_the_screen_to_compare_nothing_is_mended(MsimeSession *s) {
    const std::string keys = "96536945826";
    const std::string plain = typed(s, keys);
    CHECK_TEXT(touched(s, keys, {{2, {'6', kNear}}, {7, {'4', kNear}}}), plain);
}

void two_strayed_presses_are_mended_and_three_are_not(MsimeSession *s) {
    touched(s, "86636945826", {{0, {'9', kNear}}, {7, {'4', kNear}}});
    CHECK_TEXT(first(s), "我们喜欢");
    touched(s, "86626945826", {{0, {'9', kNear}}, {3, {'3', kNear}}, {7, {'4', kNear}}});
    CHECK(first(s) != "我们喜欢");
}

void evidence_follows_the_keys_through_editing(MsimeSession *s) {
    touched(s, kStruckH, kBesideH);
    for (int i = 0; i < 2; ++i) msime_backspace(s);
    msime_input_digit(s, '2');
    msime_input_digit(s, '6');
    CHECK_TEXT(first(s), "我们喜欢");
    for (int i = 0; i < 4; ++i) msime_backspace(s);
    for (const char key : std::string("5826")) msime_input_digit(s, key);
    CHECK(first(s) != "我们喜欢");

    touched(s, kStruckH, kBesideH);
    int at = -1;
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (std::string(msime_candidate_text(s, i)) == "我们") at = i;
    }
    CHECK(at >= 0);
    msime_select(s, at);
    CHECK_TEXT(std::string(msime_raw(s)), "945826");
    CHECK_TEXT(first(s), "喜欢");
}

bool lock(MsimeSession *s, const std::string &syllable) {
    for (int i = 0; i < msime_grid_choice_count(s); ++i) {
        if (syllable == msime_grid_choice_text(s, i)) {
            msime_grid_choose(s, i);
            return true;
        }
    }
    return false;
}

void a_locked_reading_is_not_mended(MsimeSession *s) {
    touched(s, kStruckH, kBesideH);
    CHECK(lock(s, "wo"));
    CHECK(lock(s, "men"));
    CHECK(lock(s, "xi"));
    CHECK(lock(s, "juan"));
    CHECK(msime_candidate_count(s) > 0);
    CHECK(first(s) != "我们喜欢");
}

void a_locked_reading_leaves_the_rest_to_be_mended(MsimeSession *s) {
    touched(s, kStruckH, kBesideH);
    CHECK(lock(s, "wo"));
    CHECK_TEXT(first(s), "我们喜欢");
}

void a_cut_is_kept(MsimeSession *s) {
    msime_clear(s);
    for (const char key : std::string("96636'94")) {
        if (key == '\'') {
            msime_input_letter(s, key);
        } else {
            msime_input_digit(s, key);
        }
    }
    msime_land_next_letter(s, '4', kNear);
    msime_input_digit(s, '5');
    for (const char key : std::string("826")) msime_input_digit(s, key);
    CHECK_TEXT(first(s), "我们喜欢");
    CHECK_TEXT(std::string(msime_preedit(s)), "wo'men'xi'huan");
}

void a_letter_spelled_exactly_is_not_mended(MsimeSession *s) {
    msime_clear(s);
    for (const char key : std::string("9663694")) msime_input_digit(s, key);
    msime_land_next_letter(s, '4', kNear);
    msime_input_letter(s, 'J');
    for (const char key : std::string("826")) msime_input_digit(s, key);
    CHECK(first(s) != "我们喜欢");
}

void the_mended_row_is_marked_only_when_asked(MsimeSession *s) {
    CHECK(msime_set_option_by_key(s, "quanpin.autocorrect_marker", 1) == 1);
    touched(s, kStruckH, kBesideH);
    CHECK(msime_candidate_marked(s, 0) == 1);
    CHECK(msime_set_option_by_key(s, "quanpin.autocorrect_marker", 0) == 1);
    touched(s, kStruckH, kBesideH);
    CHECK_TEXT(first(s), "我们喜欢");
    CHECK(msime_candidate_marked(s, 0) == 0);
}

void choosing_it_learns_the_meant_reading() {
    grid_fixture::Session session(kDirectory + "learned", words());
    MsimeSession *s = session.s;
    const std::string before = typed(s, kStruckH);
    touched(s, kStruckH, kBesideH);
    CHECK_TEXT(std::string(msime_select(s, 0)), "我们喜欢");
    CHECK_TEXT(typed(s, kStruckH), before);
    typed(s, kWomenXihuan);
    CHECK_TEXT(first(s), "我们喜欢");
    CHECK_TEXT(std::string(msime_candidate_source(s, 0)), "user");
}

void the_fourteen_key_grid_is_mended_too(MsimeSession *s) {
    msime_set_grid(s, 1);
    msime_clear(s);
    for (const char key : std::string("qomebzu")) msime_input_letter(s, key);
    msime_land_next_letter(s, 'g', kNear);
    for (const char key : std::string("juab")) msime_input_letter(s, key);
    CHECK_TEXT(first(s), "我们喜欢");
    msime_set_grid(s, 0);
}

} // namespace

int main() {
    std::filesystem::create_directories(kDirectory);
    {
        grid_fixture::Session session(kDirectory + "main", words());
        MsimeSession *s = session.s;
        a_press_beside_the_key_gives_the_meant_sentence(s);
        without_evidence_the_list_is_as_before(s);
        two_strayed_presses_are_mended_and_three_are_not(s);
        with_nothing_on_the_screen_to_compare_nothing_is_mended(s);
        evidence_follows_the_keys_through_editing(s);
        a_locked_reading_is_not_mended(s);
        a_locked_reading_leaves_the_rest_to_be_mended(s);
        a_cut_is_kept(s);
        a_letter_spelled_exactly_is_not_mended(s);
        the_mended_row_is_marked_only_when_asked(s);
        the_fourteen_key_grid_is_mended_too(s);
    }
    a_word_the_typed_keys_spell_stays_first();
    a_whole_dictionary_word_as_typed_is_not_mended();
    a_sentence_nearly_as_likely_as_the_mended_one_stays_first();
    mixed_spelling_on_the_screen_is_compared_too();
    choosing_it_learns_the_meant_reading();
    return report();
}
