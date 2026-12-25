#include "support.h"

#include "msime/output.h"

int main(int argc, char **argv) {
    std::setvbuf(stdout, nullptr, _IONBF, 0);
    const std::string tables = std::string(argc > 1 ? argv[1] : "../../app/src/main/assets/dict") + "/../opencc";
    const msime::Converter converter = msime::Converter::load(tables);
    const msime::Converter missing = msime::Converter::load("no-such-directory");

    msime::OutputRules rules;
    rules.converter = &converter;
    rules.traditional = true;
    CHECK(msime::convert_text("头发很干燥，abc 123", rules) == "頭髮很乾燥，abc 123");
    CHECK(msime::convert_text("里面", rules) == "裡面");
    CHECK(msime::convert_text("", rules).empty());

    for (const char *kana : {"头发の", "头发カ", "ｶ头发", "头发ㇰ"}) CHECK(msime::convert_text(kana, rules) == kana);
    for (const char *mark : {"头发・台湾", "头发ー"}) CHECK(msime::convert_text(mark, rules) != mark);

    msime::OutputRules other = rules;
    other.region = msime::Region::HongKong;
    CHECK(msime::convert_text("里面", other) == "裏面");
    other = rules;
    other.mode = msime::InputMode::English;
    CHECK(msime::convert_text("头发", other) == "頭髮");
    other = rules;
    other.full_width = true;
    other.spacing = other.spacing_within_word = true;
    CHECK(msime::convert_text("卡拉OK", other) == "卡拉OK");
    other = rules;
    other.traditional = false;
    CHECK(msime::convert_text("头发", other) == "头发");
    other = rules;
    other.converter = nullptr;
    CHECK(msime::convert_text("头发", other) == "头发");
    other.converter = &missing;
    CHECK(msime::convert_text("头发", other) == "头发");
    return report();
}
