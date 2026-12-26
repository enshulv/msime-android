#include "support.h"

#include <cstdio>
#include <string>
#include <vector>

static constexpr int kFirstPage = 6;

static int listed_at(MsimeSession *s, const std::string &word) {
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (msime_candidate_text(s, i) == word) return i;
    }
    return -1;
}

struct Case {
    const char *key;
    const char *typed;
    const char *word;
};

static void check_first_page(MsimeSession *s, const Case &item, void (*type)(MsimeSession *, const std::string &)) {
    msime_clear(s);
    type(s, item.typed);
    CHECK(listed_at(s, item.word) < 0);
    const std::string first = msime_candidate_text(s, 0);
    CHECK(msime_user_add_word(s, item.key, item.word) == 1);
    msime_clear(s);
    type(s, item.typed);
    const int at = listed_at(s, item.word);
    if (at <= 0 || at >= kFirstPage) std::printf("%s %s at %d\n", item.typed, item.word, at);
    CHECK(at > 0 && at < kFirstPage);
    CHECK(msime_candidate_text(s, 0) == first);
    CHECK(msime_user_remove_word(s, item.word) == 1);
}

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "user_word_visible");
        MsimeSession *s = fixture.s;

        for (const Case &item :
             {Case{"tang", "tang", "汤甲乙"}, Case{"bang", "bang", "帮甲乙"}, Case{"yi", "yi", "衣甲乙"},
              Case{"e", "e", "鹅甲乙"}, Case{"shi'shi", "shishi", "柿虱"}, Case{"shi'jie", "shijie", "柿界"}}) {
            check_first_page(s, item, type_letters);
        }

        msime_set_scheme(s, 1);
        msime_set_shuangpin(s, 0);
        for (const Case &item : {Case{"tang", "th", "汤甲乙"}, Case{"shi'jie", "uijp", "柿界"}}) {
            check_first_page(s, item, type_letters);
        }

        msime_set_scheme(s, 2);
        msime_set_grid(s, 0);
        for (const Case &item : {Case{"tang", "8264", "汤甲乙"}, Case{"shi'jie", "744543", "柿界"}}) {
            check_first_page(s, item, type_digits);
        }

        msime_set_scheme(s, 0);
        const std::vector<std::string> keys = {"tang", "bang", "yi", "shi", "ji"};
        std::vector<std::string> words;
        for (int i = 0; i < 500; ++i) {
            words.push_back("导" + std::to_string(i));
            CHECK(msime_user_add_word(s, keys[i % keys.size()].c_str(), words.back().c_str()) == 1);
        }
        int missing = 0;
        for (size_t k = 0; k < keys.size(); ++k) {
            msime_clear(s);
            type_letters(s, keys[k]);
            for (size_t i = k; i < words.size(); i += keys.size()) missing += listed_at(s, words[i]) < 0;
        }
        CHECK(missing == 0);
    }
    return report();
}
