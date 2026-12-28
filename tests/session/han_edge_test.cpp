#include "support.h"

#include "learning/selection.h"

#include <string>
#include <vector>

namespace {

msime::Candidate word(const std::string &text) {
    msime::Candidate candidate;
    candidate.text = text;
    candidate.source = msime::source::kQuanpin;
    return candidate;
}

std::string picked(const std::string &text, msime::HanEdge edge) {
    return msime::learning::picked_candidate({word(text)}, 0, edge).text;
}

void picks_only_han_characters() {
    CHECK(picked("中国", msime::HanEdge::First) == "中");
    CHECK(picked("中国", msime::HanEdge::Last) == "国");
    CHECK(picked("T恤", msime::HanEdge::First) == "恤");
    CHECK(picked("T恤", msime::HanEdge::Last) == "恤");
    CHECK(picked("卡拉OK", msime::HanEdge::Last) == "拉");
    CHECK(picked("\xf0\xa0\x80\x80好", msime::HanEdge::First) == "\xf0\xa0\x80\x80");
    CHECK(picked("OK", msime::HanEdge::First).empty());
    CHECK(picked("", msime::HanEdge::Last).empty());
    CHECK(msime::learning::picked_candidate({word("中")}, 1, msime::HanEdge::First).text.empty());
    CHECK(msime::learning::picked_candidate({word("中国")}, 0, std::nullopt).text == "中国");
}

void commits_one_character_without_learning(int argc, char **argv) {
    Fixture f(argc, argv, "han_edge");
    type_letters(f.s, "zhongguo");
    CHECK(std::string(msime_candidate_text(f.s, 0)) == "中国");
    CHECK(std::string(msime_select_han(f.s, 0, 0)) == "中");
    CHECK(msime_composing(f.s) == 0);
    type_letters(f.s, "zhongguo");
    CHECK(std::string(msime_select_han(f.s, 0, 1)) == "国");
    CHECK(msime_user_word_count(f.s) == 0);
}

void keeps_the_rest_of_the_composition(int argc, char **argv) {
    Fixture f(argc, argv, "han_edge_partial");
    type_letters(f.s, "zhongguo");
    int partial = -1;
    for (int i = 0; i < msime_candidate_count(f.s); ++i) {
        if (std::string(msime_candidate_text(f.s, i)) == "中") {
            partial = i;
            break;
        }
    }
    CHECK(partial >= 0);
    CHECK(std::string(msime_select_han(f.s, partial, 0)).empty());
    CHECK(std::string(msime_picked_text(f.s)) == "中");
    CHECK(std::string(msime_raw(f.s)) == "guo");
}

void leaves_the_composition_when_there_is_no_han_character(int argc, char **argv) {
    Fixture f(argc, argv, "han_edge_none");
    msime_set_option(f.s, 15, 1);
    type_letters(f.s, "NiDa");
    CHECK(std::string(msime_candidate_text(f.s, 0)) == "NiDa");
    CHECK(std::string(msime_select_han(f.s, 0, 0)).empty());
    CHECK(msime_composing(f.s) == 1);
    CHECK(std::string(msime_candidate_text(f.s, 0)) == "NiDa");
    CHECK(std::string(msime_select_han(f.s, -1, 0)).empty());
}

} // namespace

int main(int argc, char **argv) {
    picks_only_han_characters();
    commits_one_character_without_learning(argc, argv);
    keeps_the_rest_of_the_composition(argc, argv);
    leaves_the_composition_when_there_is_no_han_character(argc, argv);
    return report();
}
