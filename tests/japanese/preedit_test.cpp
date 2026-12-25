#include "session_support.h"

#include <utility>

using Style = msime::JapanesePreeditStyle;

static void check(Japanese &jp, const char *keys, const char *kana, const char *raw, const char *segmented) {
    jp.retype(keys);
    const std::pair<Style, const char *> styles[] = {
        {Style::Kana, kana}, {Style::Raw, raw}, {Style::Segmented, segmented}};
    for (const auto &[style, expected] : styles) {
        jp.style(style);
        CHECK_TEXT(jp.session.preedit(), expected);
    }
}

int main() {
    {
        Japanese jp(nullptr);
        check(jp, "monogatar", "ものがたr", "monogatar", "mo'no'ga'ta'r");
        check(jp, "kitt", "きっt", "kitt", "ki'tt");
        check(jp, "kitte", "きって", "kitte", "ki'tte");
        check(jp, "ka-nn", "かーん", "ka-nn", "ka-nn");
        check(jp, "ko-hi-", "こーひー", "ko-hi-", "ko-hi-");
        check(jp, "nihon", "にほn", "nihon", "ni'ho'n");
        check(jp, "ka'mi", "かみ", "kami", "ka'mi");
        check(jp, "kin'en", "きんえn", "kin'en", "ki'n''e'n");
    }
    {
        Japanese jp(nullptr, msime::InputMode::Chinese);
        jp.switch_temporary_japanese_on();
        check(jp, "Rmonogatar", "R'ものがたr", "Rmonogatar", "R'mo'no'ga'ta'r");
        check(jp, "R", "R", "R", "R");
    }
    return report();
}
