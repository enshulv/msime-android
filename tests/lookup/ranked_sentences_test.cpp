#include "language_support.h"
#include "msime/lookup/sentence.h"
#include "msime/resources/dictionary.h"

#include <algorithm>

using namespace msime;

namespace {

std::vector<std::string> texts_of(const std::vector<RankedSentence> &sentences) {
    std::vector<std::string> out;
    for (const auto &sentence : sentences) out.push_back(sentence.text);
    return out;
}

} // namespace

int main() {
    write_dictionary("ranked.dict", {{"wo", "我", 900000},
                                     {"wo", "窝", 100000},
                                     {"wo", "沃", 50000},
                                     {"wo", "握", 20000},
                                     {"xiang", "想", 800000},
                                     {"xiang", "象", 200000},
                                     {"xiang", "向", 100000},
                                     {"ni", "你", 900000},
                                     {"ni", "泥", 100000},
                                     {"wo'xiang", "卧像", 10}});
    Dictionary dictionary;
    CHECK(dictionary.load("ranked.dict"));
    UserDictionary user;
    DecodeOptions options;
    options.sentence_alternatives = 12;
    SentenceSearch wide(dictionary, user, options);
    wide.add({"wo", "xiang", "ni"}, 9);
    const auto texts = texts_of(wide.ranked(12));
    CHECK(!wide.ranked(1).empty() && wide.ranked(1).front().key == "wo'xiang'ni");
    CHECK(texts.size() == 12);
    CHECK(!texts.empty() && texts.front() == "我想你");
    std::vector<std::string> unique = texts;
    std::sort(unique.begin(), unique.end());
    CHECK(std::unique(unique.begin(), unique.end()) == unique.end());
    CHECK(texts_of(wide.ranked(3)) == std::vector<std::string>(texts.begin(), texts.begin() + 3));

    SentenceSearch pair(dictionary, user, options);
    pair.add({"wo", "xiang"}, 7);
    const auto two = texts_of(pair.ranked(12));
    CHECK(std::find(two.begin(), two.end(), "卧像") == two.end());

    const auto any = [](const std::string &) { return false; };
    DecodeOptions narrow;
    SentenceSearch usual(dictionary, user, narrow);
    usual.add({"wo", "xiang", "ni"}, 9);
    const auto settled = usual.settle(any);
    const auto same = wide.settle(any);
    CHECK(settled.size() == 1 && same.size() == 1 && settled[0].text == same[0].text);
    std::remove("ranked.dict");
    return report();
}
