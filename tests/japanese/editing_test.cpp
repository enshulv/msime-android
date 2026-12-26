#include "session_support.h"

int main() {
    Japanese jp(nullptr);
    jp.type("sya");
    CHECK(jp.move(-1));
    CHECK(jp.caret() == std::string("し").size());
    CHECK_TEXT(jp.session.preedit(), "しゃ");
    CHECK_TEXT(jp.session.raw(), "sya");
    CHECK_TEXTS(jp, 1, "し");

    jp.retype("sya");
    jp.session.backspace();
    CHECK_TEXT(jp.session.preedit(), "し");

    jp.retype("sya");
    jp.move(-1);
    jp.session.backspace();
    CHECK_TEXT(jp.session.preedit(), "ゃ");

    jp.retype("nka");
    jp.session.backspace();
    CHECK_TEXT(jp.session.preedit(), "ん");

    jp.retype("nka");
    jp.move(-1);
    jp.session.backspace();
    CHECK_TEXT(jp.session.preedit(), "か");

    jp.retype("kaw");
    jp.session.backspace();
    CHECK_TEXT(jp.session.preedit(), "か");

    jp.retype("sya");
    jp.move(-1);
    CHECK(jp.erase_next());
    CHECK_TEXT(jp.session.preedit(), "し");

    jp.retype("sya");
    jp.move(-1);
    jp.type("a");
    CHECK_TEXT(jp.session.preedit(), "しあゃ");
    CHECK(jp.caret() == std::string("しあ").size());

    jp.retype("ka");
    jp.move(-1);
    CHECK(jp.session.backspace());
    CHECK_TEXT(jp.session.preedit(), "か");
    CHECK(!jp.move(-1));

    jp.retype("kashi");
    jp.move(-1);
    CHECK_TEXT(jp.pick("か"), "");
    CHECK_TEXT(jp.session.preedit(), "かし");

    msime::SessionOptions options = jp.session.options();
    options.japanese_edit_by_kana = false;
    jp.session.set_options(options);
    jp.retype("sya");
    jp.session.backspace();
    CHECK_TEXT(jp.session.raw(), "sy");
    CHECK_TEXT(jp.session.preedit(), "sy");
    return report();
}
