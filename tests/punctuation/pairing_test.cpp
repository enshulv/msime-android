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
        field.press('<');
        field.press('<');
        CHECK(field.shown() == "《《|》》");
        field.press('>');
        field.press('>');
        CHECK(field.shown() == "《《》》|");
        field.press('>');
        CHECK(field.shown() == "《《》》》|");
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
        field.press('(');
        field.press('[');
        field.press(')');
        CHECK(field.shown() == "（【）|】）");
    }
    {
        Field field;
        field.press('(');
        field.right = "x" + field.right;
        field.press(')');
        CHECK(field.shown() == "（）|x）");
    }
    {
        Field field;
        field.press('(');
        PunctuationContext blind;
        const PunctuationEdit edit = field.policy.press(')', field.options, blind);
        CHECK(edit.move_right);
        CHECK(edit.insert.empty());
    }
    {
        Field field;
        field.press('(');
        PunctuationContext context;
        context.after = "）";
        context.composing = true;
        const PunctuationEdit edit = field.policy.press(')', field.options, context);
        CHECK(!edit.move_right);
        CHECK(edit.insert == "）");
    }
    {
        PunctuationPolicy policy;
        SessionOptions options;
        for (int i = 0; i < 17; ++i) policy.press('(', options, PunctuationContext{});
        int skipped = 0;
        for (int i = 0; i < 17; ++i) skipped += policy.press(')', options, PunctuationContext{}).move_right;
        CHECK(skipped == 16);
    }
    {
        Field field;
        field.options.paired_punctuation = false;
        field.press('(');
        CHECK(field.shown() == "（|");
        field.press(')');
        CHECK(field.shown() == "（）|");
    }
    {
        Field field;
        field.options.punctuation_lock = msime::PunctuationLock::English;
        field.press('(');
        CHECK(field.shown() == "(|");
    }
    {
        Field field;
        field.press('(');
        field.policy.forget_records();
        field.press(')');
        CHECK(field.shown() == "（）|）");
    }
    {
        Field field;
        field.press('(');
        field.policy.reset();
        field.press(')');
        CHECK(field.shown() == "（）|）");
    }
    {
        Field field;
        field.press('(');
        field.type("x");
        field.policy.deleted("（");
        field.press(')');
        CHECK(field.shown() == "（x）|");
    }
    {
        Field field;
        field.press('(');
        field.press('[');
        field.policy.deleted("（【");
        field.press(']');
        field.press(')');
        CHECK(field.shown() == "（【】）|");
    }
    {
        Field field;
        field.press('(');
        field.press('[');
        field.policy.deleted("（");
        field.press(')');
        CHECK(field.shown() == "（【）|】）");
    }
    {
        Field field;
        field.press('(');
        field.press('(');
        field.press(')');
        field.policy.deleted("（（");
        field.press(')');
        CHECK(field.shown() == "（（））|");
    }
    {
        Field field;
        field.press('(');
        field.policy.deleted("（】x（）");
        field.policy.deleted("x（）（");
        field.press(')');
        CHECK(field.shown() == "（）|");
    }
    {
        Field field;
        field.press('(');
        field.policy.deleted("（）x");
        field.press(')');
        CHECK(field.shown() == "（）|）");
    }
    {
        Field field;
        field.press('(');
        field.policy.deleted("（〈〉｛｝「」『』");
        field.press(')');
        CHECK(field.shown() == "（）|");
    }
    return report();
}
