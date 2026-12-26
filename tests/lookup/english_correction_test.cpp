#include "lookup/english_correction.h"
#include "support.h"

#include <vector>

using msime::EnglishWord;

namespace {

std::string joined(const std::vector<EnglishWord> &words) {
    std::string out;
    for (const auto &word : words) out += (out.empty() ? "" : " ") + word.text;
    return out;
}

std::string corrected(const std::vector<EnglishWord> &lexicon, const std::string &typed) {
    return joined(msime::EnglishCorrector(lexicon).correct(typed));
}

} // namespace

int main() {
    CHECK(msime::edit_distance("kerrage", "courage") == 3);
    CHECK(msime::edit_distance("", "abc") == 3);
    CHECK(msime::edit_distance("abc", "") == 3);
    CHECK(msime::edit_distance("same", "same") == 0);

    const std::vector<EnglishWord> lexicon = {
        {"courage", 50}, {"carriage", 90}, {"Kresge", 10}, {"car", 1000}, {"crag", 1000},
    };
    CHECK(corrected(lexicon, "kerrage") == "carriage courage Kresge");
    CHECK(corrected(lexicon, "KERRAGE") == "carriage courage Kresge");
    CHECK(corrected(lexicon, "xyzzy") == "");

    const std::vector<EnglishWord> ties = {{"corage", 5}, {"carage", 5}, {"cerage", 9}};
    CHECK(corrected(ties, "kerage") == "cerage carage corage");

    const std::vector<EnglishWord> many = {
        {"courag", 6}, {"courage", 5}, {"courages", 4}, {"curage", 3}, {"corage", 2}};
    CHECK(msime::EnglishCorrector(many).correct("kurage").size() == 4);

    const std::vector<EnglishWord> distant = {{"connectivity", 5}};
    CHECK(corrected(distant, "conectivity") == "connectivity");
    CHECK(corrected(distant, "cnctvt") == "");

    const std::vector<EnglishWord> short_words = {{"cat", 100}};
    CHECK(corrected(short_words, "caat") == "");
    return report();
}
