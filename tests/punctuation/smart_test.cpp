#include "support.h"

#include "msime/punctuation.h"

using msime::PunctuationContext;
using msime::PunctuationEdit;
using msime::PunctuationPolicy;
using msime::SessionOptions;

SessionOptions spacing_to_english() {
    SessionOptions options;
    options.smart_punctuation_space_convert = true;
    return options;
}

struct Field {
    PunctuationPolicy policy;
    SessionOptions options = spacing_to_english();
    std::string left;
    std::string right;
    uint64_t now = 1000;

    PunctuationContext context() const {
        PunctuationContext c;
        c.before = left;
        c.after = right;
        c.now_ms = now;
        return c;
    }

    void apply(const PunctuationEdit &edit) {
        if (edit.move_right) {
            const std::string closed = right.substr(0, 3);
            left += closed;
            right.erase(0, closed.size());
            return;
        }
        CHECK(left.size() >= edit.replaces.size() &&
              left.compare(left.size() - edit.replaces.size(), edit.replaces.size(), edit.replaces) == 0);
        left.erase(left.size() - edit.replaces.size());
        left += edit.insert;
        right.insert(0, edit.closing);
    }

    void press(char key) { apply(policy.press(key, options, context())); }

    void space() {
        if (const auto edit = policy.space(options, context()))
            apply(*edit);
        else
            left += " ";
    }

    void type(const std::string &text) {
        policy.interrupt();
        left += text;
    }

    void backspace() {
        policy.interrupt();
        policy.forget_pairs();
        size_t at = left.size() - 1;
        while (at > 0 && (static_cast<unsigned char>(left[at]) & 0xC0) == 0x80) --at;
        left.erase(at);
    }
};

int main() {
    const std::pair<char, const char *> converted[] = {
        {',', ","},  {'.', "."},  {'!', "!"}, {'?', "?"}, {';', ";"}, {':', ":"}, {'\\', "/"}, {'/', "/"},
        {'"', "\""}, {'\'', "'"}, {'[', "["}, {']', "]"}, {'<', "<"}, {'>', ">"}, {'(', "("},  {')', ")"}};
    for (const auto &[key, english] : converted) {
        Field field;
        field.options.paired_punctuation = false;
        field.press(key);
        field.space();
        CHECK(field.left == english);
    }
    {
        Field field;
        field.options.enumeration_comma_slash = false;
        field.press('\\');
        field.space();
        CHECK(field.left == "\\");
    }
    for (char key : {'`', '$', '^', '_'}) {
        Field field;
        field.press(key);
        const std::string mark = field.left;
        field.space();
        CHECK(field.left == mark + " ");
    }
    {
        Field field;
        field.press(',');
        field.space();
        field.space();
        CHECK(field.left == ", ");
    }
    {
        Field field;
        field.left = "你好";
        field.press(',');
        field.space();
        CHECK(field.left == "你好,");
    }
    {
        Field field;
        field.press(',');
        field.type("a");
        field.backspace();
        field.space();
        CHECK(field.left == "， ");
    }
    {
        Field field;
        field.press('(');
        field.space();
        CHECK(field.left == "（ ");
        CHECK(field.right == "）");
    }
    {
        Field field;
        field.press('"');
        field.space();
        CHECK(field.left == "“ ");
    }
    {
        Field field;
        field.press('(');
        field.press(')');
        field.space();
        CHECK(field.left == "（） ");
    }
    {
        Field field;
        field.left = "甲";
        field.press(',');
        field.left = "乙，";
        field.space();
        CHECK(field.left == "乙， ");
    }
    {
        Field field;
        field.press(',');
        field.left += "x";
        field.space();
        CHECK(field.left == "，x ");
    }
    {
        PunctuationPolicy policy;
        SessionOptions options = spacing_to_english();
        PunctuationContext blind;
        policy.press(',', options, blind);
        const auto edit = policy.space(options, blind);
        CHECK(edit && edit->replaces == "，" && edit->insert == ",");
    }
    {
        Field field;
        field.options.full_width = true;
        field.press(',');
        field.space();
        CHECK(field.left == "， ");
    }
    {
        Field field;
        field.options.smart_punctuation = false;
        field.options.smart_punctuation_direct_digit = true;
        field.left = "3";
        field.press('.');
        field.space();
        CHECK(field.left == "3。 ");
    }
    {
        Field field;
        field.options.mode = msime::InputMode::Japanese;
        field.press(',');
        field.space();
        CHECK(field.left == "、 ");
    }
    {
        Field field;
        field.options.smart_punctuation_space_convert = false;
        field.press(',');
        field.space();
        CHECK(field.left == "， ");
    }

    {
        Field field;
        field.options.smart_punctuation_direct_digit = true;
        field.left = "3";
        field.press('.');
        CHECK(field.left == "3.");
        field.type("14");
        CHECK(field.left == "3.14");
        field.press(',');
        CHECK(field.left == "3.14,");
        field.type("5");
        field.press(':');
        CHECK(field.left == "3.14,5:");
        field.type("6");
        field.press(';');
        CHECK(field.left == "3.14,5:6；");
    }
    {
        Field field;
        field.options.smart_punctuation_direct_letter = true;
        field.left = "A";
        field.press(':');
        CHECK(field.left == "A:");
        field.options.smart_punctuation_direct_digit = false;
        field.left = "3";
        field.press(':');
        CHECK(field.left == "3：");
    }
    {
        Field field;
        field.options.smart_punctuation_direct_digit = false;
        field.left = "3";
        field.press('.');
        CHECK(field.left == "3。");
    }
    {
        Field field;
        field.options.smart_punctuation_direct_digit = true;
        field.left = "３";
        field.press('.');
        CHECK(field.left == "３。");
    }
    {
        PunctuationPolicy policy;
        SessionOptions options;
        options.smart_punctuation_direct_digit = true;
        CHECK(policy.press('.', options, PunctuationContext{}).insert == "。");
    }
    {
        Field field;
        field.options.smart_punctuation_direct_digit = true;
        field.options.full_width = true;
        field.left = "3";
        field.press('.');
        CHECK(field.left == "3.");
    }

    {
        Field field;
        field.options.smart_punctuation_repeat_to_chinese = true;
        field.press(',');
        field.space();
        field.now += 2000;
        field.press(',');
        CHECK(field.left == "，");
        field.space();
        CHECK(field.left == "， ");
    }
    {
        Field field;
        field.options.smart_punctuation_repeat_to_chinese = true;
        field.press(',');
        field.space();
        field.now += 3000;
        field.press(',');
        CHECK(field.left == ",，");
    }
    {
        Field field;
        field.options.smart_punctuation_repeat_to_chinese = false;
        field.press(',');
        field.space();
        field.press(',');
        CHECK(field.left == ",，");
    }
    {
        Field field;
        field.options.smart_punctuation_repeat_to_chinese = true;
        field.options.smart_punctuation_direct_digit = true;
        field.left = "3";
        field.press('.');
        field.press('.');
        CHECK(field.left == "3。");
        field.press('.');
        CHECK(field.left == "3。。");
    }
    {
        Field field;
        field.options.smart_punctuation_repeat_to_chinese = true;
        field.press(',');
        field.space();
        field.type("a");
        field.backspace();
        field.press(',');
        CHECK(field.left == ",，");
    }
    {
        Field field;
        field.options.smart_punctuation_repeat_to_chinese = true;
        field.press(',');
        field.space();
        field.press('.');
        CHECK(field.left == ",。");
    }
    {
        Field field;
        field.options.smart_punctuation_repeat_to_chinese = true;
        field.options.paired_punctuation = false;
        field.press('"');
        field.space();
        field.press('"');
        CHECK(field.left == "“");
        field.press('"');
        CHECK(field.left == "“”");
    }
    {
        Field field;
        field.options.smart_punctuation_repeat_to_chinese = true;
        field.press(',');
        field.space();
        field.options.full_width = true;
        field.press(',');
        CHECK(field.left == ",，");
    }
    return report();
}
