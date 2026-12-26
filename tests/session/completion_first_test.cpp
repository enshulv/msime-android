#include "grid_fixture.h"
#include "msime/capi/english.h"
#include "msime/capi/punctuation.h"
#include "msime/resources/latin_words.h"

#include <string>

using grid_fixture::Session;
using grid_fixture::Words;

namespace {

std::string first(MsimeSession *s) {
    return msime_candidate_count(s) > 0 ? msime_candidate_text(s, 0) : "";
}

std::string source_of(MsimeSession *s, int at) {
    return msime_candidate_count(s) > at ? msime_candidate_source(s, at) : "";
}

void start(MsimeSession *s, const std::string &letters) {
    msime_clear(s);
    type_letters(s, letters);
}

std::string punctuated(MsimeSession *s, char mark) {
    CHECK(msime_punctuation_press_at(s, mark, "", "", 0, 0, 0) == 1);
    CHECK(msime_composing(s) == 0);
    return msime_edit_insert(s);
}

void ends_as(MsimeSession *s, const std::string &letters, const std::string &expected) {
    for (const auto end : {msime_finish, msime_enter, msime_space}) {
        start(s, letters);
        CHECK_TEXT(std::string(end(s)), expected);
        CHECK(msime_composing(s) == 0);
    }
    start(s, letters);
    CHECK_TEXT(punctuated(s, ','), expected + ",");
}

void completion_follows_the_letters(MsimeSession *s, const std::string &letters, const std::string &completion) {
    start(s, letters);
    CHECK_TEXT(first(s), letters);
    CHECK_TEXT(source_of(s, 0), "raw");
    CHECK(has_candidate(s, completion));
    ends_as(s, letters, letters);
}

} // namespace

int main() {
    const Words words{{{"ni", "你", 100}, {"hao", "好", 100}, {"ni'hao", "你好", 1000}},
                      {{"iphone", "iPhone", 500}, {"zqxw", "Zqxwv", 500}}};
    Session session("completion_first", words);
    MsimeSession *s = session.s;
    msime_set_scheme(s, 0);
    msime_set_option(s, 11, 1);
    CHECK(msime_set_option_by_key(s, "android.chinese_punctuation", 0) == 1);
    msime::latin_words() = {{"iPhone手机", {"i", "p", "h", "o", "n", "e", "shou", "ji"}, false, 41},
                            {"Vlog手记", {"v", "l", "o", "g", "shou", "ji"}, false, 40},
                            {"Plog手记", {"p", "l", "o", "g", "shou", "ji"}, false, 40},
                            {"Nabl手记", {"n", "a", "b", "l", "shou", "ji"}, false, 1},
                            {"T恤", {"t", "xu"}, false, 90},
                            {"T恤衫", {"t", "xu", "shan"}, false, 80}};

    completion_follows_the_letters(s, "Vlog", "Vlog手记");
    completion_follows_the_letters(s, "plog", "Plog手记");

    start(s, "iphon");
    CHECK_TEXT(first(s), "iPhone");
    CHECK_TEXT(std::string(msime_raw(s)), "iphon");
    CHECK_TEXT(std::string(msime_enter(s)), "iPhone");
    start(s, "iphon");
    CHECK_TEXT(punctuated(s, ','), "iPhone,");

    start(s, "iPhone");
    CHECK_TEXT(first(s), "iPhone");
    CHECK_TEXT(source_of(s, 0), "english");
    CHECK(has_candidate(s, "iPhone手机"));
    ends_as(s, "iPhone", "iPhone");

    start(s, "txu");
    CHECK_TEXT(first(s), "T恤");
    start(s, "txus");
    CHECK_TEXT(first(s), "txus");

    start(s, "vlogshouji");
    CHECK_TEXT(first(s), "Vlog手记");

    start(s, "nabl");
    CHECK(std::string(msime_select(s, 1)) == "Nabl手记");

    return report();
}
