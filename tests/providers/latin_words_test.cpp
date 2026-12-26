#include "msime/learning/user_dictionary.h"
#include "providers/latin.h"
#include "support.h"

#include <string>
#include <vector>

using namespace msime;

static std::vector<std::string> codes_of(const std::string &syllable) {
    return {syllable};
}

static std::vector<std::string> xiaohe(const std::string &syllable) {
    if (syllable == "xu") return {"xu"};
    if (syllable == "chao") return {"ic", "vv"};
    return {};
}

static std::string matched(const std::vector<LatinWord> &words, const std::string &keys,
                           const providers::SyllableCodes &codes = codes_of) {
    std::string out;
    for (const auto &offer : providers::latin(words, keys, codes)) out += (out.empty() ? "" : " ") + offer.text;
    return out;
}

int main() {
    const std::vector<LatinWord> words = {
        {"T恤", {"t", "xu"}, false, 90},
        {"T恤衫", {"t", "xu", "shan"}, false, 80},
        {"卡拉OK", {"ka", "la", "o", "k"}, false, 70},
        {"Nabla算子", {"n", "a", "b", "l", "a", "suan", "zi"}, false, 60},
        {"浙E", {"zhe", "e"}, true, 50},
        {"B超", {"b", "chao"}, false, 40},
        {"T型", {"t", "xing"}, false, 30},
    };

    CHECK(matched(words, "txu") == "T恤 T恤衫");
    CHECK(matched(words, "TXU") == "T恤 T恤衫");
    CHECK(matched(words, "tx") == "");
    CHECK(matched(words, "t") == "");
    CHECK(matched(words, "nabla") == "Nabla算子");
    CHECK(matched(words, "nab") == "");
    CHECK(matched(words, "zhe") == "");
    CHECK(matched(words, "zhee") == "浙E");
    CHECK(matched(words, "kala") == "");
    CHECK(matched(words, "kalaok") == "卡拉OK");
    CHECK(matched(words, "t'xu") == "T恤 T恤衫");
    CHECK(matched(words, "txushan") == "T恤衫");
    CHECK(matched(words, "txus") == "T恤衫");

    CHECK(matched(words, "txu", xiaohe) == "T恤 T恤衫");
    CHECK(matched(words, "bic", xiaohe) == "B超");
    CHECK(matched(words, "bvv", xiaohe) == "B超");

    std::vector<LatinWord> many;
    int weight = 0;
    for (const char *text : {"T恤甲", "T恤乙", "T恤丙", "T恤丁"})
        many.push_back({text, {"t", "xu", "shan"}, false, ++weight});
    CHECK(matched(many, "txu") == "T恤丁 T恤丙");
    CHECK(matched(many, "txushan") == "T恤丁 T恤丙 T恤乙 T恤甲");

    const std::vector<LatinWord> bundled = {
        {"T恤", {"t", "xu"}, false, 90}, {"T绪", {"t", "xu"}, false, 50}, {"T恤衫", {"t", "xu", "shan"}, false, 80}};
    UserDictionary user;
    const auto add = [&](const std::string &key, const std::string &text, int64_t weight) {
        user.commit({learning::EntryRecord{
            {DictionaryKind::Latin, key, text}, weight * learning::kWeightUnit, 0, learning::Origin::Added, 1}});
    };
    add("t'xu", "T绪", 10);
    add("t'xu", "T许", 20);
    add("t'xu'bao", "T恤包", 10);
    add("zhe'e", "浙E", 10);
    add("t'xu", "T需", 10);
    user.commit({learning::DeleteRecord{{DictionaryKind::Latin, "t'xu", "T需"}, 2}});
    const std::vector<LatinWord> mine = providers::user_latin_words(user);
    const auto both = [&](const std::string &typed) {
        std::string out;
        for (const auto &offer : providers::latin(bundled, typed, codes_of, mine))
            out += (out.empty() ? "" : " ") + offer.text;
        return out;
    };
    CHECK(both("txu") == "T许 T绪 T恤 T恤衫 T恤包");
    CHECK(both("zhee") == "浙E");
    CHECK(both("zhe") == "");

    const std::vector<LatinWord> heavy = {{"K歌甲", {"k", "ge", "jia"}, false, 90000},
                                          {"K歌乙", {"k", "ge", "yi"}, false, 80000}};
    add("k'ge'bing", "K歌丙", 10);
    const std::vector<LatinWord> added = providers::user_latin_words(user);
    std::string offered;
    for (const auto &offer : providers::latin(heavy, "kge", codes_of, added))
        offered += (offered.empty() ? "" : " ") + offer.text;
    CHECK(offered == "K歌甲 K歌丙");

    return report();
}
