#include "msime/capi/gloss.h"
#include "support.h"

#include <string>

namespace {

std::string look(MsimeGloss *table, const char *word, int limit = 1) {
    return table ? msime_gloss_lookup(table, word, limit) : "unopened";
}

std::string note(MsimeGloss *table, const char *phrase) {
    return table ? msime_gloss_phrase(table, phrase) : "unopened";
}

} // namespace

int main(int argc, char **argv) {
    const std::string dict = argc > 1 ? argv[1] : "../../app/src/main/assets/dict";

    MsimeGloss *chinese = msime_gloss_open((dict + "/chinese_gloss.msd").c_str());
    MsimeGloss *english = msime_gloss_open((dict + "/english_gloss.msd").c_str());
    MsimeGloss *phonetics = msime_gloss_open((dict + "/english_phonetics.msd").c_str());
    CHECK(!look(chinese, "苹果", 2).empty());
    CHECK(look(chinese, "苹果", 2).find("apple") != std::string::npos);
    CHECK(look(chinese, "苹果", 1).find('\n') == std::string::npos);
    CHECK(!look(english, "test").empty());
    CHECK(look(phonetics, "test") == "tɛst");
    CHECK(look(english, "qzxvqzxv").empty());
    CHECK(look(english, "").empty());

    MsimeGloss *phrases = msime_gloss_open((std::string(MSIME_FIXTURE_DIR) + "/phrases_fixture.msd").c_str());
    CHECK(note(phrases, "according to") == "根据；按照");
    CHECK(note(phrases, "ice-cream") == "冰激凌");
    CHECK(note(phrases, "ice cream") == "冰淇淋");
    CHECK(note(phrases, "3-dimensional") == "三维的");
    CHECK(note(phrases, "hello there").empty());
    CHECK(note(phrases, "icecream").empty());
    CHECK(note(phrases, "no such phrase").empty());

    CHECK(msime_gloss_open((dict + "/no_such_table.msd").c_str()) == nullptr);
    CHECK(msime_gloss_open(argv[0]) == nullptr);
    CHECK(msime_gloss_open(nullptr) == nullptr);

    msime_gloss_close(chinese);
    msime_gloss_close(english);
    msime_gloss_close(phonetics);
    msime_gloss_close(phrases);
    msime_gloss_close(nullptr);
    return report();
}
