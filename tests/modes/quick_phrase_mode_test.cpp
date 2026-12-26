#include "mode_support.h"

int main(int argc, char **argv) {
    Fixture fixture(argc, argv, "quick_phrase_mode");
    MsimeSession *s = fixture.s;

    const std::string address = "name@example.com";
    const std::string password = "邮箱密码在保险柜";
    const std::string lines = "第一行\n第二行";
    msime_add_quick_phrase(s, "yx", address.c_str());
    msime_add_quick_phrase(s, "yxm", password.c_str());
    msime_add_quick_phrase(s, "dz", lines.c_str());

    CHECK_LIST(s, "Ky", address, password);
    CHECK(by_mode(s));
    CHECK(std::string(msime_candidate_source(s, 0)) == "phrase");
    CHECK(std::string(msime_preedit(s)) == "Ky");
    CHECK_LIST(s, "Kyxm", password);
    CHECK_LIST(s, "Kdz", lines);
    msime_add_quick_phrase(s, "Zz", "大写编码");
    CHECK_LIST(s, "Kzz", "大写编码");
    CHECK_LIST(s, "Kdz", lines);
    CHECK(std::string(msime_space(s)) == lines);
    CHECK_LIST(s, "Kqq");
    CHECK(std::string(msime_space(s)) == "Kqq");

    enter_keys(s, "K");
    CHECK(by_mode(s));
    CHECK(msime_candidate_count(s) == 0);
    CHECK(std::string(msime_space(s)) == "K");

    enter_keys(s, "Kname");
    CHECK(msime_candidate_count(s) == 0);

    for (int i = 0; i < 120; ++i) {
        const std::string code = std::string("q") + static_cast<char>('a' + i / 26) + static_cast<char>('a' + i % 26);
        msime_add_quick_phrase(s, code.c_str(), ("短语" + std::to_string(i)).c_str());
    }
    enter_keys(s, "Kq");
    CHECK(msime_candidate_count(s) == 100);
    CHECK(std::string(msime_candidate_text(s, 0)) == "短语0");
    CHECK(std::string(msime_candidate_text(s, 1)) == "短语1");

    enter_keys(s, "niK");
    CHECK(!by_mode(s));

    msime_set_option_by_key(s, "utility.quick_phrase", 0);
    enter_keys(s, "Ky");
    CHECK(!by_mode(s));
    CHECK(std::string(msime_available_modes(s)).find('K') == std::string::npos);
    msime_set_option_by_key(s, "utility.quick_phrase", 1);
    msime_set_scheme(s, 1);
    CHECK_LIST(s, "Kyxm", password);
    msime_set_scheme(s, 3);
    enter_keys(s, "Ky");
    CHECK(!by_mode(s));

    return report();
}
