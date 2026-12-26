#include "wubi_fixture.h"

#include "msime/capi/wubi.h"

int main(int argc, char **argv) {
    {
        WubiFixture f(argc, argv, "counting");
        const auto in_pinyin = [&f](const std::string &input) {
            msime_clear(f.s);
            msime_set_scheme(f.s, 0);
            type_letters(f.s, input);
        };
        const auto in_mixed = [&f](const std::string &input) {
            msime_clear(f.s);
            msime_set_scheme(f.s, 3);
            return f.enter(input);
        };
        f.option("input.wubi_mixed_pinyin", 1);

        const int words = msime_user_word_count(f.s);
        in_pinyin("chongmao");
        msime_select(f.s, f.find("虫"));
        msime_select(f.s, f.find("猫"));
        CHECK(msime_user_word_count(f.s) == words + 1);
        CHECK(in_mixed("chon").empty());
        CHECK(f.raw() == "chon");

        const auto add_and_pin = [&](const std::string &code, const std::string &word) {
            CHECK(msime_user_add_word(f.s, code.c_str(), word.c_str()) == 1);
            in_pinyin(code);
            CHECK(f.find(word) >= 0);
            CHECK(msime_pin_candidate(f.s, word.c_str()) == 1);
        };
        add_and_pin("seng", "㙶");
        CHECK(in_mixed("seng").empty());
        CHECK(f.raw() == "seng");
        add_and_pin("neng", "㙃");
        CHECK(in_mixed("neng") == "能干");

        CHECK(msime_wubi_add_word(f.s, "bang", "帮手") == 1);
        CHECK(in_mixed("bang").empty());
        CHECK(f.raw() == "bang");
    }
    return report();
}
