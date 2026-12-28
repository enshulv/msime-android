#include "msime/capi/english.h"
#include "msime/capi/punctuation.h"
#include "support.h"

namespace {

int index_of(MsimeSession *s, const std::string &text) {
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (text == msime_candidate_text(s, i)) return i;
    }
    return -1;
}

void start(MsimeSession *s, int mode, const std::string &letters) {
    msime_clear(s);
    msime_set_mode(s, mode);
    type_letters(s, letters);
}

std::string punctuated(MsimeSession *s, char mark, size_t highlight = 0) {
    CHECK(msime_punctuation_press_at(s, mark, "", "", 0, 0, static_cast<int>(highlight)) == 1);
    CHECK(msime_composing(s) == 0);
    return msime_edit_insert(s);
}

std::string ended(MsimeSession *s, const char *(*end)(MsimeSession *)) {
    const std::string text = end(s);
    CHECK(msime_composing(s) == 0);
    return text;
}

constexpr int kChinese = 0;
constexpr int kEnglish = 1;

} // namespace

int main(int argc, char **argv) {
    Fixture fixture(argc, argv, "finish_composition");
    MsimeSession *s = fixture.s;
    CHECK(msime_set_option_by_key(s, "android.chinese_punctuation", 0) == 1);

    for (const auto end : {msime_finish, msime_enter}) {
        start(s, kChinese, "nihao");
        CHECK(std::string(msime_select(s, index_of(s, "你"))).empty());
        const std::string rest = msime_candidate_text(s, 0);
        CHECK(ended(s, end) == "你" + rest);
    }

    start(s, kChinese, "nihaov");
    CHECK(punctuated(s, ',') == "nihaov,");
    for (const auto end : {msime_finish, msime_enter}) {
        start(s, kChinese, "nihaov");
        CHECK(ended(s, end) == "nihaov");
    }

    for (const std::string typed : {"iPhone", "zhongV", "nihaoVV"}) {
        start(s, kChinese, typed);
        CHECK(punctuated(s, ',') == typed + ",");
        for (const auto end : {msime_finish, msime_enter, msime_space}) {
            start(s, kChinese, typed);
            CHECK(ended(s, end) == typed);
        }
    }

    start(s, kChinese, "Yhello");
    CHECK(ended(s, msime_finish) == "hello");

    start(s, kChinese, "Yhello");
    CHECK(ended(s, msime_enter) == "Yhello");

    start(s, kChinese, "Yhello");
    CHECK(punctuated(s, ',') == "hello,");

    start(s, kChinese, "Yhello");
    CHECK(std::string(msime_space(s)) == "hello ");

    start(s, kEnglish, "hel");
    const int held = index_of(s, "held");
    CHECK(held > 0);
    CHECK(punctuated(s, ',', static_cast<size_t>(held)) == "held,");

    start(s, kEnglish, "hel");
    CHECK(punctuated(s, ',') == "hel,");

    start(s, kEnglish, "hel");
    CHECK(std::string(msime_finish_at(s, index_of(s, "held"))) == "held");
    CHECK(msime_composing(s) == 0);

    return report();
}
