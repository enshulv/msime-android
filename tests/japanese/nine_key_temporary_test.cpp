#include "session_support.h"

int main(int argc, char **argv) {
    const std::string dict_dir = argc > 1 ? argv[1] : "../../app/src/main/assets/dict";
    Japanese jp("J", msime::InputMode::Chinese);
    CHECK(jp.pinyin.load(dict_dir + "/pinyin.msd"));
    jp.session.set_scheme(msime::InputScheme::NineKey);

    jp.switch_temporary_japanese_on();
    CHECK(jp.session.enter_mode('R'));
    jp.type("kawai");
    CHECK_TEXT(jp.pick("川"), "");
    CHECK(jp.session.reading().mode == 'R');
    CHECK_TEXT(jp.session.preedit(), "川R'い");

    for (int i = 0; i < 8 && jp.session.composing(); ++i) jp.session.backspace();
    CHECK(!jp.session.composing());
    jp.session.input_digit('6');
    jp.session.input_digit('4');
    CHECK(jp.session.space().find("川") == std::string::npos);
    return report();
}
