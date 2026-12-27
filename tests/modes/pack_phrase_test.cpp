#include "mode_support.h"
#include "msime/capi/pack_phrases.h"

#include <algorithm>
#include <chrono>

namespace {

size_t found_at(const std::vector<std::string> &list, const std::string &text) {
    return static_cast<size_t>(std::find(list.begin(), list.end(), text) - list.begin());
}

size_t times(const std::vector<std::string> &list, const std::string &text) {
    return static_cast<size_t>(std::count(list.begin(), list.end(), text));
}

} // namespace

int main(int argc, char **argv) {
    Fixture fixture(argc, argv, "pack_phrase");
    MsimeSession *s = fixture.s;

    msime_add_quick_phrase(s, "dz", "用户地址");
    msime_set_pack_phrases(
        s, "dza\t甲\t0\ndz\t示例路 2 号\t0\ndz\t用户地址\t0\ndz\t乙\t0\ndza\t甲\t0\nDz\t丙\t0\nbroken\n");
    CHECK_LIST(s, "Kdz", "用户地址", "示例路 2 号", "乙", "丙", "甲");
    CHECK(std::string(msime_candidate_source(s, 1)) == "phrase");
    CHECK_LIST(s, "Kdza", "甲");
    CHECK(std::string(msime_space(s)) == "甲");

    std::string many;
    for (int i = 0; i < 120; ++i) many += "q\t短语" + std::to_string(i) + "\t0\n";
    msime_set_pack_phrases(s, many.c_str());
    enter_keys(s, "Kq");
    CHECK(msime_candidate_count(s) == 100);

    msime_set_pack_phrases(s, "");
    CHECK_LIST(s, "Kdz", "用户地址");

    enter_keys(s, "ni");
    const std::vector<std::string> plain = texts(s);
    msime_set_pack_phrases(s, "ni\t页尾\t0\nni\t第三\t3\nnih\t不该出现\t0\n");
    enter_keys(s, "ni");
    std::vector<std::string> mixed = texts(s);
    CHECK(found_at(mixed, "第三") == 2);
    CHECK(found_at(mixed, "页尾") == 5);
    CHECK(found_at(mixed, "不该出现") == mixed.size());
    CHECK(mixed.size() == plain.size() + 2);
    CHECK(mixed.size() > 1 && plain.size() > 1 && mixed[0] == plain[0] && mixed[1] == plain[1]);

    msime_set_pack_phrases(s, "ni\t先\t2\nni\t后\t2\n");
    enter_keys(s, "ni");
    mixed = texts(s);
    CHECK(found_at(mixed, "先") == 1);
    CHECK(found_at(mixed, "后") == 2);

    const std::string first = plain.empty() ? std::string() : plain.front();
    msime_set_pack_phrases(s, ("ni\t" + first + "\t3\n").c_str());
    enter_keys(s, "ni");
    mixed = texts(s);
    CHECK(found_at(mixed, first) == 0);
    CHECK(times(mixed, first) == 1);

    msime_set_pack_phrases(s, "zzzz\t最后\t100\n");
    enter_keys(s, "zzzz");
    mixed = texts(s);
    CHECK(times(mixed, "最后") == 1);

    std::string crowded;
    for (int i = 0; i < 500; ++i) crowded += "ni\t短语" + std::to_string(i) + "\t0\n";
    crowded += "ni\t插队\t2\n";
    msime_set_pack_phrases(s, crowded.c_str());
    enter_keys(s, "ni");
    CHECK(found_at(texts(s), "插队") == 1);

    std::string same_digits;
    for (int i = 0; i < 32000; ++i) same_digits += "ni\t词条" + std::to_string(i) + "\t0\n";
    msime_set_pack_phrases(s, same_digits.c_str());
    msime_set_scheme(s, 2);
    msime_set_grid(s, 0);
    enter_keys(s, "6");
    const auto started = std::chrono::steady_clock::now();
    msime_input_digit(s, '4');
    CHECK(std::chrono::steady_clock::now() - started < std::chrono::milliseconds(1500));
    CHECK(times(texts(s), "词条0") == 1);
    msime_set_scheme(s, 0);

    msime_set_pack_phrases(s, "ni\t页尾\t0\nni\t第三\t3\n");
    msime_set_option_by_key(s, "utility.quick_phrase_candidates", 0);
    enter_keys(s, "ni");
    CHECK(texts(s) == plain);

    return report();
}
