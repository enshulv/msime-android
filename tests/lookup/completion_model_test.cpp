#include "language_support.h"

#include "lookup/completion.h"
#include "msime/resources/dictionary.h"
#include "msime/resources/language_model.h"

#include <string>
#include <vector>

using namespace msime;

namespace {

Candidate first_choice() {
    Candidate first;
    first.text = "中华人民";
    first.key = "zhong'hua'ren'min";
    first.source = Source::Quanpin;
    first.consumed_raw = 14;
    return first;
}

struct Words {
    Dictionary dictionary;

    Words(const std::string &name, std::vector<DictionaryEntry> entries) {
        entries.push_back({"zhong'hua'ren'min", "中华人民", 1000});
        write_dictionary(name + ".msd", entries);
        CHECK(dictionary.load(name + ".msd"));
    }

    std::string completed(const LanguageModel *model) const {
        const auto found = complete_long_word(first_choice(), dictionary, 4, model);
        return found ? found->text : std::string();
    }
};

void check_text(const std::string &got, const std::string &expected, int line) {
    if (got == expected) return;
    std::printf("FAIL line %d: \"%s\", expected \"%s\"\n", line, got.c_str(), expected.c_str());
    ++g_failures;
}

#define EXPECT_TEXT(actual, expected) check_text(actual, expected, __LINE__)

const DictionaryEntry kRepublic{"zhong'hua'ren'min'gong'he'guo", "中华人民共和国", 10};
const DictionaryEntry kArmy{"zhong'hua'ren'min'jie'fang'jun", "中华人民解放军", 10};
const DictionaryEntry kDaily{"zhong'hua'ren'min'ri", "中华人民日", 10};

ModelWords words_after_the_first(std::vector<std::pair<std::string, double>> bigrams) {
    return {{{"中华人民", -2.0}, {"共和国", -4.0}, {"解放军", -4.0}, {"日", -2.0}, {"万岁", -4.0}}, std::move(bigrams)};
}

} // namespace

int main() {
    LanguageModel republic;
    CHECK(republic.load(build_model("completion_republic", words_after_the_first({{"中华人民 共和国", -0.5}}))));
    LanguageModel both;
    CHECK(both.load(build_model(
        "completion_both",
        words_after_the_first({{"中华人民 共和国", -1.5}, {"中华人民 解放军", -0.5}, {"中华人民 日", -0.1}}))));
    LanguageModel unrelated;
    CHECK(unrelated.load(build_model("completion_unrelated", words_after_the_first({{"共和国 万岁", -0.5}}))));
    LanguageModel whole;
    CHECK(whole.load(build_model("completion_whole", {{{"中华人民", -2.0}, {"中华人民解放军", -3.0}}, {}})));

    const Words floor_weight("completion_floor", {kRepublic, kArmy, kDaily});
    EXPECT_TEXT(floor_weight.completed(nullptr), "");
    EXPECT_TEXT(floor_weight.completed(&unrelated), "");
    EXPECT_TEXT(floor_weight.completed(&republic), "中华人民共和国");
    EXPECT_TEXT(floor_weight.completed(&both), "中华人民解放军");
    EXPECT_TEXT(floor_weight.completed(&whole), "中华人民解放军");

    const Words weighted("completion_weighted", {{kRepublic.key, kRepublic.value, 500}, kArmy});
    EXPECT_TEXT(weighted.completed(nullptr), "中华人民共和国");
    EXPECT_TEXT(weighted.completed(&both), "中华人民解放军");
    EXPECT_TEXT(weighted.completed(&unrelated), "中华人民共和国");

    LanguageModel above;
    CHECK(above.load(build_model("completion_above", words_after_the_first({{"中华人民 共和国", -3.4}}))));
    LanguageModel below;
    CHECK(below.load(build_model("completion_below", words_after_the_first({{"中华人民 共和国", -3.6}}))));
    EXPECT_TEXT(floor_weight.completed(&above), "中华人民共和国");
    EXPECT_TEXT(floor_weight.completed(&below), "");

    LanguageModel crossing;
    CHECK(crossing.load(build_model("completion_crossing", {{{"中华", -2.0}, {"人民", -2.0}, {"人民共和国", -4.0}},
                                                            {{"中华 人民共和国", -0.5}, {"中华 人民", -1.0}}})));
    EXPECT_TEXT(floor_weight.completed(&crossing), "中华人民共和国");

    const DictionaryEntry kChemical{"zhong'hua'ren'min'jie'fang'jun", "中化人民解放军", 10};
    const Words two_beginnings("completion_two_beginnings", {kRepublic, kChemical});
    LanguageModel beginnings;
    CHECK(beginnings.load(build_model("completion_beginnings",
                                      {{{"中华人民", -1.0}, {"中化人民", -4.0}, {"共和国", -4.0}, {"解放军", -4.0}},
                                       {{"中华人民 共和国", -0.5}, {"中化人民 解放军", -0.1}}})));
    Candidate guessed = first_choice();
    guessed.text = "中华仁敏";
    guessed.source = Source::Sentence;
    const auto found = complete_long_word(guessed, two_beginnings.dictionary, 4, &beginnings);
    EXPECT_TEXT(found ? found->text : std::string(), "中化人民解放军");

    const LanguageModel empty;
    EXPECT_TEXT(weighted.completed(&empty), "中华人民共和国");
    EXPECT_TEXT(floor_weight.completed(&empty), "");
    return report();
}
