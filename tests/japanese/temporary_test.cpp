#include "session_support.h"

int main(int argc, char **argv) {
    const std::string dict_dir = argc > 1 ? argv[1] : "../../app/src/main/assets/dict";
    {
        Japanese jp(nullptr, msime::InputMode::Chinese);
        CHECK(jp.pinyin.load(dict_dir + "/pinyin.dict"));
        jp.type("Rka");
        CHECK(jp.index_of("か") < 0);
        CHECK(jp.session.preedit().find('R') == std::string::npos);
        CHECK(jp.session.available_modes().find('R') == std::string::npos);
    }
    {
        Japanese jp("J", msime::InputMode::Chinese);
        jp.switch_temporary_japanese_on();
        CHECK(jp.pinyin.load(dict_dir + "/pinyin.dict"));
        jp.type("Rhashi");
        CHECK_TEXTS(jp, 2, "橋", "箸");
        CHECK_TEXT(jp.session.space(), "橋");
        CHECK(!jp.session.composing());
        jp.type("ni");
        CHECK(jp.index_of("你") >= 0);
        jp.session.clear_composition();

        jp.type("Rkawai");
        CHECK_TEXT(jp.pick("川"), "");
        CHECK_TEXT(jp.session.preedit(), "川R'い");
        CHECK_TEXTS(jp, 1, "い");
        CHECK_TEXT(jp.pick("い"), "川い");
        CHECK(!jp.session.composing());

        jp.type("R");
        CHECK(jp.session.candidates().empty());
        CHECK(jp.session.backspace());
        CHECK(!jp.session.composing());
        CHECK(jp.session.available_modes().find('R') != std::string::npos);

        msime::SessionOptions options = jp.session.options();
        options.r_mode = false;
        jp.session.set_options(options);
        jp.type("Rka");
        CHECK(jp.index_of("か") < 0);
        CHECK(jp.session.available_modes().find('R') == std::string::npos);
    }
    {
        Japanese jp("J");
        jp.switch_temporary_japanese_on();
        CHECK(jp.pinyin.load(dict_dir + "/pinyin.dict"));
        jp.type("Rni");
        CHECK_TEXT(jp.pick("你"), "你");
        CHECK(!jp.session.composing());
        jp.type("Rma");
        CHECK(jp.index_of("吗") >= 0);
        jp.session.clear_composition();
        jp.type("ka");
        CHECK(jp.index_of("蚊") >= 0);
    }
    return report();
}
