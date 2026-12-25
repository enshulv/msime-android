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

    void apply(const PunctuationEdit &edit) {
        if (edit.move_right) {
            const std::string closed = right.substr(0, 3);
            left += closed;
            right.erase(0, closed.size());
            return;
        }
        left.erase(left.size() - edit.replaces.size());
        left += edit.insert;
        right.insert(0, edit.closing);
    }

    void press(char key) {
        PunctuationContext context;
        context.before = left;
        context.after = right;
        apply(policy.press(key, options, context));
    }

    void type(const std::string &text) {
        policy.interrupt();
        left += text;
    }

    std::string shown() const { return left + "|" + right; }
};

int main() {
    const std::pair<char, const char *> pairs[] = {{'"', "“|”"},   {'\'', "‘|’"},  {'[', "【|】"},
                                                   {'(', "（|）"}, {'<', "《|》"}, {'{', "{|}"}};
    for (const auto &[key, expected] : pairs) {
        Field field;
        field.press(key);
        CHECK(field.shown() == expected);
    }
    {
        Field field;
        field.press('(');
        field.type("你好");
        field.press(')');
        CHECK(field.shown() == "（你好）|");
    }
    {
        Field field;
        field.press('"');
        field.press('"');
        CHECK(field.shown() == "“”|");
        field.press('"');
        CHECK(field.shown() == "“”“|”");
    }
    {
        Field field;
        field.press('(');
        field.press('[');
        field.press(')');
        CHECK(field.shown() == "（【）|】）");
    }
    {
        Field field;
        field.press('(');
        field.policy.forget_pairs();
        field.press(')');
        CHECK(field.shown() == "（）|）");
    }
    {
        Field field;
        field.options.paired_punctuation = false;
        field.press('(');
        CHECK(field.shown() == "（|");
        field.press(')');
        CHECK(field.shown() == "（）|");
    }
    return report();
}
