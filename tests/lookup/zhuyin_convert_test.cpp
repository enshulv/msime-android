#include "support.h"

#include "msime/lookup/zhuyin.h"
#include "msime/schemes/zhuyin.h"

#include <map>

namespace {

using Table = std::map<std::string, std::vector<msime::ZhuyinWord>>;

std::string convert(const Table &table, const std::vector<std::string> &syllables,
                    const std::vector<msime::FixedSpan> &fixed = {}) {
    const auto segments = msime::convert_zhuyin(syllables, fixed, [&](const std::string &reading) {
        auto found = table.find(reading);
        return found == table.end() ? std::vector<msime::ZhuyinWord>() : found->second;
    });
    std::string out;
    for (const auto &segment : segments) {
        if (!out.empty()) out += "/";
        out += segment.text;
    }
    return out;
}

class Learned : public msime::Dictionary {
  public:
    bool loaded() const override { return true; }

    const std::vector<const msime::WordItem *> &lookup(const std::string &key) const override {
        return key == "ㄋㄧˇ" ? words_ : none_;
    }

  private:
    msime::WordItem raised_{"ㄋㄧˇ", "", "妳", 5, 0, 200000000};
    msime::WordItem common_{"ㄋㄧˇ", "", "你", 100, 0};
    std::vector<const msime::WordItem *> words_{&raised_, &common_};
    std::vector<const msime::WordItem *> none_;
};

void candidates_keep_the_dictionary_weight_next_to_the_learned_order() {
    const Learned words;
    const std::string keys = "su3";
    const auto out = msime::decode_zhuyin(keys, msime::parse_dachen(keys), {}, &words);
    CHECK(out.candidates.size() == 3);
    if (out.candidates.size() != 3) return;
    CHECK(out.candidates[0].text == "妳");
    CHECK(out.candidates[1].text == "妳");
    CHECK(out.candidates[1].weight == 5);
    CHECK(out.candidates[2].text == "你");
    CHECK(out.candidates[2].weight == 100);
}

} // namespace

int main() {
    candidates_keep_the_dictionary_weight_next_to_the_learned_order();
    const Table pairs{{"a", {{"A", 900}}}, {"b", {{"B", 900}}}, {"a b", {{"AB", 1}}}};
    CHECK(convert(pairs, {"a", "b"}) == "AB");

    Table tie{{"a", {{"你", 50}}}, {"c", {{"嗎", 10}}}, {"a b", {{"你好", 40}}}, {"b c", {{"好嗎", 60}}}};
    CHECK(convert(tie, {"a", "b", "c"}) == "你/好嗎");
    tie["a b"] = {{"你好", 400}};
    CHECK(convert(tie, {"a", "b", "c"}) == "你好/嗎");

    CHECK(convert(Table{{"a", {{"A", 1}}}}, {"a", "b", "a"}) == "A/b/A");
    CHECK(convert(Table{}, {}).empty());

    const Table longer{{"a b c d", {{"ABCD", 1}}}, {"a b", {{"AB", 999}}}, {"c d", {{"CD", 999}}}};
    CHECK(convert(longer, {"a", "b", "c", "d"}) == "ABCD");
    const Table uneven{{"a b c", {{"ABC", 1}}}, {"d", {{"D", 1}}}, {"a b", {{"AB", 999}}}, {"c d", {{"CD", 999}}}};
    CHECK(convert(uneven, {"a", "b", "c", "d"}) == "ABC/D");

    CHECK(convert(longer, {"a", "b", "c", "d"}, {{1, 2, "XY"}}) == "a/XY/d");
    CHECK(convert(longer, {"a", "b", "c", "d"}, {{0, 2, "XY"}}) == "XY/CD");
    CHECK(convert(longer, {"a", "b"}, {{0, 4, "stale"}}) == "AB");

    const Table first{{"a", {{"A1", 5}, {"A2", 5}}}};
    CHECK(convert(first, {"a"}) == "A1");

    const auto measured = msime::convert_zhuyin({"a", "b"}, {{0, 2, "XY"}},
                                                [](const std::string &) { return std::vector<msime::ZhuyinWord>(); });
    CHECK(measured.size() == 1 && measured[0].syllables == 2);
    return report();
}
