#include "support.h"

#include <string>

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

} // namespace

int main(int argc, char **argv) {
    Fixture fixture(argc, argv, "transposition");
    MsimeSession *s = fixture.s;
    CHECK(msime_set_option_by_key(s, "quanpin.autocorrect_transposition", 1) == 1);
    CHECK(msime_set_option_by_key(s, "quanpin.autocorrect_neighbor", 1) == 1);

    CHECK(top_of(s, "womenmigntian") == "我们明天");
    CHECK(top_of(s, "womnigtianzaolaigongsi") == "我明天早来公司");
    CHECK(top_of(s, "jintain") == "今天");
    CHECK(top_of(s, "nihoa") == "你好");
    const std::string zheng = top_of(s, "zhegn");
    CHECK(zheng == "正" || zheng == "整" || zheng == "真" || zheng == "政" || zheng == "证" || zheng == "征");

    for (const char *keys :
         {"womenmtyiqi", "wjtqsb", "wojtianqshangb", "womenmt", "nihaom", "daij", "bubianjiag", "cangqion",
          "zhefenwenjianxuyaojingliqianzihoucain", "qingwenxishoujianzain", "woyquxgang"}) {
        CHECK(msime_set_option_by_key(s, "quanpin.autocorrect_transposition", 0) == 1);
        CHECK(msime_set_option_by_key(s, "quanpin.autocorrect_neighbor", 0) == 1);
        const std::string plain = top_of(s, keys);
        CHECK(msime_set_option_by_key(s, "quanpin.autocorrect_transposition", 1) == 1);
        CHECK(msime_set_option_by_key(s, "quanpin.autocorrect_neighbor", 1) == 1);
        CHECK(top_of(s, keys) == plain);
    }
    CHECK(top_of(s, "nihao") == "你好");
    return report();
}
