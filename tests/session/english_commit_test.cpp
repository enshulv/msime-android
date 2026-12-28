#include "msime/capi/correction.h"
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

bool user_has(MsimeSession *s, const std::string &word) {
    for (int i = 0; i < msime_user_word_count(s); ++i) {
        if (word == msime_user_word_text(s, i)) return true;
    }
    return false;
}

void option(MsimeSession *s, const char *key, int value) {
    CHECK(msime_set_option_by_key(s, key, value) == 1);
}

constexpr int kChinese = 0;
constexpr int kEnglish = 1;

} // namespace

int main(int argc, char **argv) {
    Fixture fixture(argc, argv, "english_commit");
    MsimeSession *s = fixture.s;

    start(s, kEnglish, "hel");
    CHECK(std::string(msime_space(s)) == "hel ");
    CHECK(!msime_composing(s));
    CHECK(std::string(msime_space(s)) == " ");

    start(s, kEnglish, "hel");
    CHECK(std::string(msime_select(s, index_of(s, "help"))) == "help ");

    start(s, kEnglish, "hel");
    CHECK(msime_input_digit(s, '2') == 0);
    CHECK(std::string(msime_raw(s)) == "hel");

    start(s, kEnglish, "Tes");
    CHECK(std::string(msime_select(s, index_of(s, "Test"))) == "Test ");

    start(s, kEnglish, "nasa");
    CHECK(index_of(s, "NASA") >= 0);
    CHECK(std::string(msime_select(s, index_of(s, "NASA"))) == "NASA ");

    start(s, kEnglish, "qzxv");
    CHECK(std::string(msime_select(s, 0)) == "qzxv ");

    option(s, "input.english_commit_with_space", 0);
    start(s, kEnglish, "hel");
    CHECK(std::string(msime_space(s)) == "hel");
    start(s, kEnglish, "hel");
    CHECK(std::string(msime_select(s, index_of(s, "help"))) == "help");
    option(s, "input.english_commit_with_space", 1);

    start(s, kEnglish, "dogs");
    CHECK(msime_input_letter(s, '\'') == 0);
    CHECK(std::string(msime_space(s)) == "dogs ");

    start(s, kEnglish, "hello");
    CHECK(std::string(msime_finish(s)) == "hello");
    CHECK(!msime_composing(s));
    CHECK(msime_user_word_count(s) == 0);

    start(s, kChinese, "nihao");
    CHECK(std::string(msime_finish(s)) == "你好");

    option(s, "android.chinese_punctuation", 0);
    for (const char mark : {',', '\'', '-'}) {
        start(s, kEnglish, "don");
        CHECK(msime_punctuation_press(s, mark, "", "", 0, 0) == 1);
        CHECK(std::string(msime_edit_insert(s)) == std::string("don") + mark);
        CHECK(!msime_composing(s));
    }
    option(s, "android.chinese_punctuation", 1);

    start(s, kEnglish, "Msime");
    CHECK(std::string(msime_space(s)) == "Msime ");
    CHECK(!user_has(s, "Msime"));

    option(s, "input.enter_learns_english_word", 0);
    start(s, kEnglish, "Msime");
    CHECK(std::string(msime_enter(s)) == "Msime");
    CHECK(!user_has(s, "Msime"));
    option(s, "input.enter_learns_english_word", 1);

    option(s, "android.learning", 0);
    start(s, kEnglish, "Msime");
    CHECK(std::string(msime_enter(s)) == "Msime");
    CHECK(!user_has(s, "Msime"));
    option(s, "android.learning", 1);

    start(s, kEnglish, "hello");
    CHECK(std::string(msime_enter(s)) == "hello");
    CHECK(!user_has(s, "hello"));

    start(s, kEnglish, std::string(65, 'q'));
    CHECK(std::string(msime_enter(s)) == std::string(65, 'q'));
    CHECK(!user_has(s, std::string(65, 'q')));

    start(s, kChinese, "nihao");
    CHECK(std::string(msime_enter(s)) == "你好");
    CHECK(!user_has(s, "nihao"));

    start(s, kChinese, "Nihao");
    CHECK(std::string(msime_enter(s)) == "Nihao");
    CHECK(!user_has(s, "Nihao"));

    start(s, kEnglish, "Msime");
    CHECK(std::string(msime_enter(s)) == "Msime");
    CHECK(user_has(s, "Msime"));
    const int learned = msime_user_word_count(s);
    start(s, kEnglish, "Msime");
    msime_enter(s);
    CHECK(msime_user_word_count(s) == learned);

    start(s, kEnglish, "msi");
    CHECK(index_of(s, "Msime") >= 0);
    start(s, kEnglish, "msime");
    CHECK(index_of(s, "Msime") == 0);

    start(s, kChinese, "Zzqword");
    CHECK(std::string(msime_enter(s)) == "Zzqword");
    CHECK(user_has(s, "Zzqword"));
    start(s, kEnglish, "zzq");
    CHECK(index_of(s, "Zzqword") >= 0);

    start(s, kChinese, "msime");
    CHECK(has_candidate(s, "Msime"));

    start(s, kEnglish, "MSIM");
    CHECK(index_of(s, "MSIME") >= 0);
    CHECK(msime_delete_candidate(s, "MSIME") == 1);
    CHECK(!user_has(s, "Msime"));
    CHECK(index_of(s, "MSIME") < 0);

    start(s, kEnglish, "kerrage");
    CHECK(msime_pin_candidate(s, "courage") == 0);
    CHECK(msime_delete_candidate(s, "courage") == 0);
    CHECK(std::string(msime_select(s, index_of(s, "courage"))) == "courage ");

    option(s, "quanpin.autocorrect_marker", 1);
    start(s, kEnglish, "kerrage");
    CHECK(msime_candidate_marked(s, index_of(s, "courage")) == 1);
    option(s, "quanpin.autocorrect_marker", 0);
    start(s, kEnglish, "kerrage");
    CHECK(msime_candidate_marked(s, index_of(s, "courage")) == 0);
    option(s, "quanpin.autocorrect_marker", 1);

    msime_set_scheme(s, 2);
    option(s, "android.chinese_punctuation", 0);
    start(s, kEnglish, "hel");
    const std::string first = msime_candidate_text(s, 0);
    CHECK(first != "hel");
    CHECK(std::string(msime_space(s)) == first + " ");
    start(s, kEnglish, "hel");
    CHECK(msime_punctuation_press(s, ',', "", "", 0, 0) == 1);
    CHECK(std::string(msime_edit_insert(s)) == first + ",");
    CHECK(!msime_composing(s));
    start(s, kEnglish, "hel");
    CHECK(std::string(msime_enter(s)) == first);
    CHECK(!msime_composing(s));
    CHECK(!user_has(s, first));
    start(s, kEnglish, "hel");
    CHECK(std::string(msime_finish(s)) == first);
    CHECK(!msime_composing(s));

    return report();
}
