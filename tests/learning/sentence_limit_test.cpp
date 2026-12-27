#include "grid_fixture.h"

#include <string>

namespace {

grid_fixture::Words single_characters() {
    return {{{"ni", "你", 100},
             {"hao", "好", 100},
             {"ma", "吗", 100},
             {"wo", "我", 100},
             {"shi", "是", 100},
             {"de", "的", 100},
             {"bu", "不", 100},
             {"zai", "在", 100}},
            {}};
}

int words_kept_after_choosing_twice(const std::string &name, int scheme, const std::string &keys,
                                    const std::string &sentence) {
    grid_fixture::Session session(name, single_characters());
    MsimeSession *s = session.s;
    msime_set_scheme(s, scheme);
    for (int i = 0; i < 2; ++i) {
        msime_clear(s);
        grid_fixture::type(s, keys);
        CHECK_TEXT(std::string(msime_candidate_text(s, 0)), sentence);
        if (i == 0) CHECK_TEXT(std::string(msime_candidate_source(s, 0)), "sentence");
        msime_select(s, 0);
    }
    return msime_user_word_count(s);
}

} // namespace

int main() {
    constexpr int kQuanpin = 0;
    constexpr int kNineKey = 2;
    CHECK(words_kept_after_choosing_twice("sentence_seven", kQuanpin, "nihaomawoshidebu", "你好吗我是的不") == 1);
    CHECK(words_kept_after_choosing_twice("sentence_eight", kQuanpin, "nihaomawoshidebuzai", "你好吗我是的不在") == 0);
    CHECK(words_kept_after_choosing_twice("sentence_seven_keys", kNineKey, "6442662967443328", "你好吗我是的不") == 1);
    CHECK(words_kept_after_choosing_twice("sentence_eight_keys", kNineKey, "6442662967443328924", "你好吗我是的不在") ==
          0);
    return report();
}
