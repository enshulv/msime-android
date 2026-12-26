#include "support.h"

#include "msime/output.h"

using msime::Candidate;
using msime::InputMode;
using msime::InputScheme;
using msime::OutputRules;
namespace source = msime::source;

static Candidate word(const std::string &text, const char *from) {
    Candidate candidate;
    candidate.text = text;
    candidate.source = from;
    return candidate;
}

int main(int argc, char **argv) {
    std::setvbuf(stdout, nullptr, _IONBF, 0);
    const std::string tables = std::string(argc > 1 ? argv[1] : "../../app/src/main/assets/dict") + "/../opencc";
    const msime::Converter converter = msime::Converter::load(tables);

    OutputRules traditional;
    traditional.converter = &converter;
    traditional.traditional = true;

    for (const char *from :
         {source::kQuanpin, source::kJianpin, source::kFuzzy, source::kSentence, source::kPrefix, source::kUser,
          source::kCompletion, source::kNineKey, source::kVMode, source::kDateTime, "cloud", "ai"})
        CHECK(msime::display_text(word("头发", from), traditional) == "頭髮");
    for (const char *from : {source::kEnglish, source::kRaw, source::kSymbol, source::kEmoji, source::kKaomoji,
                             source::kRadical, source::kQuickPhrase, source::kJapanese, source::kEnglishCorrection})
        CHECK(msime::display_text(word("头发", from), traditional) == "头发");
    {
        const Candidate candidate = word("头发", source::kUser);
        msime::display_text(candidate, traditional);
        CHECK(candidate.text == "头发");
    }
    for (auto mode : {InputMode::English, InputMode::Japanese}) {
        OutputRules rules = traditional;
        rules.mode = mode;
        CHECK(msime::display_text(word("头发", source::kQuanpin), rules) == "头发");
    }
    {
        OutputRules rules = traditional;
        rules.scheme = InputScheme::Zhuyin;
        CHECK(msime::display_text(word("头发", source::kQuanpin), rules) == "头发");
    }
    {
        OutputRules rules = traditional;
        rules.converter = nullptr;
        CHECK(msime::display_text(word("头发", source::kQuanpin), rules) == "头发");
        rules = traditional;
        rules.traditional = false;
        CHECK(msime::display_text(word("头发", source::kQuanpin), rules) == "头发");
    }

    OutputRules spaced;
    spaced.spacing = true;
    spaced.spacing_within_word = true;
    CHECK(msime::display_text(word("卡拉OK", source::kQuanpin), spaced) == "卡拉 OK");
    CHECK(msime::display_text(word("T恤", source::kUser), spaced) == "T 恤");
    CHECK(msime::display_text(word("第3人称", source::kSentence), spaced) == "第 3 人称");
    CHECK(msime::display_text(word("卡拉 OK", "cloud"), spaced) == "卡拉 OK");
    CHECK(msime::display_text(word("卡拉，OK", "ai"), spaced) == "卡拉，OK");
    CHECK(msime::display_text(word("卡拉ＯＫ", source::kQuanpin), spaced) == "卡拉ＯＫ");
    CHECK(msime::display_text(word("卡拉😀OK", source::kQuanpin), spaced) == "卡拉😀OK");
    for (const char *from : {source::kEnglish, source::kRaw, source::kSymbol, source::kEmoji, source::kKaomoji,
                             source::kDateTime, source::kQuickPhrase, source::kVMode, source::kJapanese})
        CHECK(msime::display_text(word("卡拉OK", from), spaced) == "卡拉OK");
    for (auto mode : {InputMode::English, InputMode::Japanese}) {
        OutputRules rules = spaced;
        rules.mode = mode;
        CHECK(msime::display_text(word("卡拉OK", source::kQuanpin), rules) == "卡拉OK");
    }
    {
        OutputRules rules = spaced;
        rules.scheme = InputScheme::Zhuyin;
        CHECK(msime::display_text(word("卡拉OK", source::kQuanpin), rules) == "卡拉OK");
        rules = spaced;
        rules.spacing = false;
        CHECK(msime::display_text(word("卡拉OK", source::kQuanpin), rules) == "卡拉OK");
        rules = spaced;
        rules.spacing_within_word = false;
        CHECK(msime::display_text(word("卡拉OK", source::kQuanpin), rules) == "卡拉OK");
    }

    OutputRules wide;
    wide.full_width = true;
    CHECK(msime::display_text(word("T恤", source::kQuanpin), wide) == "Ｔ恤");
    CHECK(msime::display_text(word("nihao", source::kRaw), wide) == "ｎｉｈａｏ");
    CHECK(msime::display_text(word("hello", source::kEnglish), wide) == "ｈｅｌｌｏ");
    CHECK(msime::display_text(word("a@b.c", source::kQuickPhrase), wide) == "a@b.c");
    CHECK(msime::display_text(word("(^_^)", source::kKaomoji), wide) == "(^_^)");
    CHECK(msime::keyed_text("1", wide) == "１");
    CHECK(msime::keyed_text(" ", wide) == "　");
    CHECK(msime::keyed_text("，かな汉", wide) == "，かな汉");
    {
        OutputRules rules = wide;
        rules.mode = InputMode::English;
        CHECK(msime::keyed_text("a", rules) == "a");
        CHECK(msime::display_text(word("hello", source::kEnglish), rules) == "hello");
        rules.mode = InputMode::Japanese;
        CHECK(msime::keyed_text("a", rules) == "ａ");
        CHECK(msime::keyed_text("a", OutputRules{}) == "a");
    }
    {
        OutputRules both = spaced;
        both.full_width = true;
        CHECK(msime::display_text(word("卡拉OK", source::kQuanpin), both) == "卡拉　ＯＫ");
    }
    {
        msime::SessionOptions options;
        options.traditional = true;
        options.chinese_ascii_spacing = true;
        options.chinese_ascii_spacing_within_word = true;
        options.full_width = true;
        options.mode = InputMode::Japanese;
        options.scheme = InputScheme::Wubi;
        const OutputRules rules = msime::output_rules(options, &converter, msime::Region::HongKong);
        CHECK(rules.traditional && rules.spacing && rules.spacing_within_word && rules.full_width);
        CHECK(rules.mode == InputMode::Japanese && rules.scheme == InputScheme::Wubi);
        CHECK(rules.converter == &converter && rules.region == msime::Region::HongKong);
    }
    return report();
}
