#include "session_support.h"

#include "msime/output.h"
#include "msime/punctuation.h"
#include "pipeline/typed_punctuation.h"

#include <functional>

namespace {

struct Marks {
    Japanese jp;
    msime::PunctuationPolicy policy;
    msime::ShownText shown;

    explicit Marks(msime::InputMode mode = msime::InputMode::Japanese) : jp("J", mode) {}

    msime::PunctuationEdit press(char key, msime::PunctuationContext context = {}) {
        return msime::pipeline::type_punctuation(jp.session, policy, shown, key, context);
    }

    std::string mark(char key) {
        jp.session.clear_composition();
        return press(key).insert;
    }

    void options(const std::function<void(msime::SessionOptions &)> &change) {
        msime::SessionOptions next = jp.session.options();
        change(next);
        jp.session.set_options(next);
    }
};

} // namespace

int main(int argc, char **argv) {
    const std::string dict_dir = argc > 1 ? argv[1] : "../../app/src/main/assets/dict";
    {
        Marks marks;
        marks.options([](msime::SessionOptions &o) { o.paired_punctuation = false; });
        const std::pair<char, const char *> table[] = {
            {',', "、"}, {'.', "。"}, {'!', "！"}, {'?', "？"}, {'[', "「"}, {']', "」"}, {'{', "『"},  {'}', "』"},
            {'(', "（"}, {')', "）"}, {';', "；"}, {':', "："}, {'/', "・"}, {'~', "〜"}, {'\\', "\\"}, {'$', "$"},
            {'^', "^"},  {'_', "_"},  {'`', "`"},  {'<', "<"},  {'>', ">"},  {'"', "\""}};
        for (const auto &[key, want] : table) CHECK_TEXT(marks.mark(key), want);
        CHECK_TEXT(msime::pipeline::standalone_mark(marks.policy, ',', marks.jp.session.options()), "、");

        marks.options([](msime::SessionOptions &o) { o.full_width = true; });
        CHECK_TEXT(marks.mark('.'), "。");
        CHECK_TEXT(marks.mark('~'), "〜");
        CHECK_TEXT(marks.mark('$'), "＄");

        marks.options([](msime::SessionOptions &o) {
            o.full_width = false;
            o.chinese_punctuation = false;
        });
        CHECK_TEXT(marks.mark(','), ",");
        CHECK_TEXT(marks.mark('['), "[");
        marks.options([](msime::SessionOptions &o) { o.full_width = true; });
        CHECK_TEXT(marks.mark(','), "，");
    }
    {
        Marks marks;
        marks.options([](msime::SessionOptions &o) { o.paired_punctuation = true; });
        const char openers[] = {'[', '{', '('};
        const char closers[] = {']', '}', ')'};
        const char *opening[] = {"「", "『", "（"};
        const char *closing[] = {"」", "』", "）"};
        for (size_t i = 0; i < 3; ++i) {
            const msime::PunctuationEdit open = marks.press(openers[i]);
            CHECK_TEXT(open.insert, opening[i]);
            CHECK_TEXT(open.closing, closing[i]);
            msime::PunctuationContext inside;
            inside.after = closing[i];
            const msime::PunctuationEdit close = marks.press(closers[i], inside);
            CHECK(close.move_right);
            CHECK_TEXT(close.insert, "");
        }
        CHECK_TEXT(marks.press('<').closing, "");

        marks.options([](msime::SessionOptions &o) { o.paired_punctuation = false; });
        CHECK_TEXT(marks.press('[').closing, "");
    }
    {
        Marks marks;
        marks.options([](msime::SessionOptions &o) { o.smart_punctuation = true; });
        msime::PunctuationContext after_digit;
        after_digit.before = "1";
        CHECK_TEXT(marks.press('.', after_digit).insert, "。");
    }
    {
        Marks marks;
        marks.jp.type("kitte");
        const std::string top = marks.jp.texts(1).at(0);
        CHECK_TEXT(marks.press('.').insert, top + "。");
        CHECK(!marks.jp.session.composing());

        marks.jp.type("kawai");
        msime::PunctuationContext highlighted;
        highlighted.highlight = static_cast<size_t>(marks.jp.index_of("川"));
        CHECK_TEXT(marks.press(',', highlighted).insert, "川い、");
        CHECK(!marks.jp.session.composing());

        marks.jp.type("kawai");
        CHECK_TEXT(marks.jp.pick("川"), "");
        const std::string rest = marks.jp.texts(1).at(0);
        CHECK_TEXT(marks.press(',').insert, "川" + rest + "、");

        marks.jp.type("ka");
        const std::string ka = marks.jp.texts(1).at(0);
        CHECK_TEXT(marks.press('$').insert, ka + "$");

        marks.jp.type("ko");
        CHECK_TEXT(marks.press('-').insert, "");
        CHECK_TEXT(marks.jp.session.preedit(), "こー");
        marks.jp.session.clear_composition();

        marks.jp.type("'");
        CHECK_TEXT(marks.press('.').insert, "。");
        CHECK(!marks.jp.session.composing());
    }
    {
        Marks marks(msime::InputMode::Chinese);
        CHECK(marks.jp.pinyin.load(dict_dir + "/pinyin.msd"));
        CHECK_TEXT(marks.mark(','), "，");
        marks.jp.switch_temporary_japanese_on();
        marks.jp.type("Rhashi");
        CHECK_TEXT(marks.press('.').insert, "橋。");
        marks.jp.type("Rhashi");
        CHECK_TEXT(marks.press('/').insert, "橋・");
        marks.jp.type("R");
        CHECK_TEXT(marks.press(',').insert, "、");
        CHECK(!marks.jp.session.composing());
        marks.jp.type("ni");
        CHECK_TEXT(marks.press(',').insert, "你，");
    }
    return report();
}
