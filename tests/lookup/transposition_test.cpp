#include "language_support.h"

#include "msime/capi/language_model.h"
#include "msime/lookup/lattice.h"

#include <algorithm>
#include <cstdio>
#include <string>
#include <vector>

using namespace msime;

namespace {

std::string top(MsimeSession *s) {
    return msime_candidate_count(s) > 0 ? msime_candidate_text(s, 0) : "";
}

std::string top_of(MsimeSession *s, const char *keys) {
    msime_clear(s);
    type_letters(s, keys);
    const std::string first = top(s);
    if (msime_candidate_consumed(s, 0) != static_cast<int>(std::string(msime_raw(s)).size())) return "partial " + first;
    return first;
}

std::string top_three(MsimeSession *s, const char *keys) {
    msime_clear(s);
    type_letters(s, keys);
    std::string out;
    for (int i = 0; i < msime_candidate_count(s) && i < 3; ++i) out += std::string(msime_candidate_text(s, i)) + " ";
    return out;
}

void a_typed_abbreviation_word_stays_ahead_of_the_swap() {
    const std::vector<DictionaryEntry> words = {{"shi'bai", "失败", 58781},    {"sha'bi", "傻逼", 11775},
                                                {"yi'dian", "一点", 300200},   {"yi'dan", "一旦", 107721},
                                                {"zhong'guo", "中国", 500000}, {"zhe'gu'niang", "这姑娘", 1777},
                                                {"zheng", "正", 48858}};
    write_dictionary("abbreviated.dict", words);
    Dictionary dict;
    CHECK(dict.load("abbreviated.dict"));
    std::remove("abbreviated.dict");
    DecodeOptions options;
    options.correction.transposition = true;
    const auto ranked = [&](const char *input) {
        std::vector<Candidate> out = decode_quanpin(input, dict, options);
        std::stable_sort(out.begin(), out.end(), [](const Candidate &a, const Candidate &b) {
            if (a.whole != b.whole) return a.whole > b.whole;
            return a.score > b.score;
        });
        std::vector<std::string> texts;
        for (const auto &candidate : out) texts.push_back(candidate.text);
        return texts;
    };
    const auto lost = ranked("shbai");
    CHECK(lost.front() == "失败");
    CHECK(std::find(lost.begin(), lost.end(), "傻逼") == lost.end());
    CHECK(ranked("shabi").front() == "傻逼");
    const auto little = ranked("ydian");
    CHECK(little.size() > 1 && little[0] == "一点" && little[1] == "一旦");
    CHECK(ranked("zhognguo").front() == "中国");
    CHECK(ranked("zhegn").front() == "正");
}

} // namespace

int main(int argc, char **argv) {
    Fixture fixture(argc, argv, "transposition");
    stop_sentence_clock(fixture.s);
    MsimeSession *s = fixture.s;
    MsimeLanguageModel *model = msime_language_model_open((fixture.dict_dir + "/../model/sc.lm").c_str());
    CHECK(model);
    msime_set_language_model(s, model);
    CHECK(msime_set_option_by_key(s, "quanpin.autocorrect_transposition", 1) == 1);
    CHECK(msime_set_option_by_key(s, "quanpin.autocorrect_neighbor", 1) == 1);

    CHECK(top_of(s, "womenmigntian") == "我们明天");
    CHECK(top_of(s, "womnigtianzaolaigongsi") == "我明天早来公司");
    CHECK(top_of(s, "jintain") == "今天");
    CHECK(top_of(s, "nihoa") == "你好");
    const std::string zheng = top_of(s, "zhegn");
    CHECK(zheng == "正" || zheng == "整" || zheng == "真" || zheng == "政" || zheng == "证" || zheng == "征");

    for (const char *keys : {"womenmtyiqi", "wjtqsb", "wojtianqshangb", "womenmt", "nihaom", "daij", "bubianjiag",
                             "zhefenwenjianxuyaojingliqianzihoucain", "qingwenxishoujianzain", "woyquxgang",
                             "xiexienidbangzhu", "wojtianqushangban", "womailyibenshu"}) {
        CHECK(msime_set_option_by_key(s, "quanpin.autocorrect_transposition", 0) == 1);
        CHECK(msime_set_option_by_key(s, "quanpin.autocorrect_neighbor", 0) == 1);
        const std::string plain = top_of(s, keys);
        CHECK(msime_set_option_by_key(s, "quanpin.autocorrect_transposition", 1) == 1);
        CHECK(msime_set_option_by_key(s, "quanpin.autocorrect_neighbor", 1) == 1);
        CHECK(top_of(s, keys) == plain);
    }
    CHECK(top_of(s, "nihao") == "你好");
    CHECK(top_three(s, "ydian").find("傻逼") == std::string::npos);
    a_typed_abbreviation_word_stays_ahead_of_the_swap();
    CHECK(top_of(s, "tamenzzaikaihui") == "他们在开会");
    return report();
}
