#include "support.h"

#include "msime/punctuation.h"

using msime::PunctuationContext;
using msime::PunctuationEdit;
using msime::PunctuationPolicy;
using msime::SessionOptions;

struct Field {
    PunctuationPolicy policy;
    SessionOptions options;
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
    for (const auto &[key, english] : {std::pair<char, const char *>{',', ","}, {'.', "."}, {'\\', "/"}, {'(', "("}}) {
        Field field;
        field.options.paired_punctuation = false;
        field.press(key);
        field.space();
        CHECK(field.left == english);
        field.space();
        CHECK(field.left == std::string(english) + " ");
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
        field.type("14");
        CHECK(field.left == "3.14");
    }
    {
        Field field;
        field.options.smart_punctuation_direct_letter = true;
        field.left = "A";
        field.press(':');
        CHECK(field.left == "A:");
    }
    {
        Field field;
        field.left = "3";
        field.press('.');
        CHECK(field.left == "3。");
    }
    {
        Field field;
        field.options.smart_punctuation_repeat_to_chinese = true;
        field.press(',');
        field.space();
        field.now += 2000;
        field.press(',');
        CHECK(field.left == "，");
        field.press(',');
        field.space();
        field.now += 3000;
        field.press(',');
        CHECK(field.left == "，,，");
    }
    return report();
}
