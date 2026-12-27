#include "msd_writer.h"
#include "msime/capi/english.h"
#include "support.h"

#include <string>
#include <vector>

namespace {

constexpr int kChinese = 0;
constexpr int kEnglish = 1;

const std::string kPhrases = std::string(MSIME_FIXTURE_DIR) + "/phrases_fixture.msd";

int index_of(MsimeSession *s, const std::string &text) {
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (text == msime_candidate_text(s, i)) return i;
    }
    return -1;
}

std::vector<std::string> phrases(MsimeSession *s) {
    std::vector<std::string> out;
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (std::string(msime_candidate_source(s, i)) == "english_phrase") out.push_back(msime_candidate_text(s, i));
    }
    return out;
}

void start(MsimeSession *s, int mode, const std::string &letters) {
    msime_clear(s);
    msime_set_mode(s, mode);
    type_letters(s, letters);
}

using List = std::vector<std::string>;

} // namespace

int main(int argc, char **argv) {
    Fixture fixture(argc, argv, "english_phrases");
    MsimeSession *s = fixture.s;

    start(s, kEnglish, "accordingt");
    CHECK(phrases(s).empty());
    const std::string without = join_candidates(s, 1000);

    CHECK(msime_load_english_phrases(s, "/nowhere/phrases.msd") == 0);
    CHECK(msime_load_english_phrases(s, argv[0]) == 0);
    start(s, kEnglish, "accordingt");
    CHECK(join_candidates(s, 1000) == without);

    CHECK(msime_load_english_phrases(s, kPhrases.c_str()) == 1);
    start(s, kEnglish, "accordingt");
    CHECK(join_candidates(s, 2) == "according to");
    CHECK(std::string(msime_candidate_source(s, 0)) == "english_phrase");

    start(s, kEnglish, "inspiteof");
    CHECK(join_candidates(s, 2) == "in spite of");

    start(s, kEnglish, "alot");
    CHECK((phrases(s) == List{"a lot", "a lot of"}));
    CHECK(join_candidates(s, 2) == "a lot | a lot of");

    start(s, kEnglish, "icecrea");
    CHECK(join_candidates(s, 3) == "ice cream | ice cream cone | ice-cream");

    start(s, kEnglish, "dimensional");
    CHECK(join_candidates(s, 4) == "dimensional | 2-dimensional | 3-dimensional | 4-dimensional");

    start(s, kEnglish, "give");
    CHECK(index_of(s, "give") == 0);
    CHECK(index_of(s, "give up") == msime_candidate_count(s) - 1);
    CHECK(index_of(s, "given") > 0);

    start(s, kEnglish, "Accordingt");
    CHECK(join_candidates(s, 1) == "According to");
    start(s, kEnglish, "ALOT");
    CHECK(join_candidates(s, 2) == "A LOT | A LOT OF");

    start(s, kEnglish, "alot");
    CHECK(msime_candidate_actions(s, 0) == 0);
    CHECK(std::string(msime_select(s, 0)) == "a lot ");
    start(s, kEnglish, "dimensional");
    CHECK(std::string(msime_select(s, index_of(s, "3-dimensional"))) == "3-dimensional");
    start(s, kEnglish, "alot");
    CHECK(std::string(msime_space(s)) == "alot ");
    CHECK(msime_user_word_count(s) == 0);

    msime_set_option_by_key(s, "general.cn_en_mixed_input_min_chars", 1);
    for (const char *letters : {"accordingt", "giveup", "alot", "icecream"}) {
        start(s, kChinese, letters);
        CHECK(phrases(s).empty());
        CHECK(!has_candidate(s, "give up") && !has_candidate(s, "a lot") && !has_candidate(s, "according to"));
    }

    msime_set_mode(s, kEnglish);
    msime_set_scheme(s, 2);
    msime_clear(s);
    type_digits(s, "2568");
    CHECK(msime_candidate_count(s) > 0);
    CHECK(phrases(s).empty());
    msime_set_scheme(s, 0);

    const std::string affixed = fixture.user_data + "/affix_phrases.msd";
    CHECK(msd_writer::write(affixed, {{"qzxable", "-qzx-able", 1000, ""},
                                      {"qzxable", "qzx able", 999, ""},
                                      {"qzxable", "qzx-able", 998, ""},
                                      {"qzxable", "qzx-able-", 997, ""}}));
    CHECK(msime_load_english_phrases(s, affixed.c_str()) == 1);
    start(s, kEnglish, "qzxable");
    CHECK((phrases(s) == List{"qzx able", "qzx-able"}));

    const std::string many = fixture.user_data + "/many_phrases.msd";
    std::vector<msd_writer::Record> records;
    for (int i = 0; i < 1005; ++i) {
        std::string tail{static_cast<char>('a' + i / 26 % 26), static_cast<char>('a' + i % 26),
                         static_cast<char>('a' + i / 676)};
        records.push_back({"qzx" + tail, "qzx " + tail, 1000, ""});
    }
    CHECK(msd_writer::write(many, records));
    CHECK(msime_load_english_phrases(s, many.c_str()) == 1);
    start(s, kEnglish, "qzx");
    CHECK(phrases(s).size() == 1000);

    CHECK(msime_load_english_phrases(s, nullptr) == 0);
    start(s, kEnglish, "accordingt");
    CHECK(join_candidates(s, 1000) == without);

    return report();
}
