#include "session_support.h"

#include <algorithm>

int main() {
    {
        Japanese jp("J");
        jp.type("hashi");
        CHECK_TEXTS(jp, 5, "橋", "箸", "走る", "はし", "ハシ");
        jp.retype("shin'you");
        CHECK(jp.index_of("信用") >= 0 && jp.index_of("信用") < jp.index_of("新要素"));
        jp.retype("watashiha");
        CHECK(jp.index_of("私は") >= 0 && jp.index_of("私は") < jp.index_of("私は走る"));
        jp.retype("kawai");
        CHECK(jp.index_of("可愛い") >= 0 && jp.index_of("可愛い") < jp.index_of("川"));
        const int kawa = jp.index_of("川");
        CHECK(kawa >= 0 && jp.session.candidates()[static_cast<size_t>(kawa)].consumed_raw == 4);
        jp.retype("-");
        CHECK_TEXTS(jp, 1000, "ー", "-");
        jp.retype("ka");
        CHECK_TEXTS(jp, 3, "か", "カ", "蚊");
    }
    {
        Japanese jp("L");
        jp.type("ko-hi-");
        CHECK_TEXTS(jp, 1, "コーヒー");
        jp.retype("paso");
        CHECK(jp.index_of("パソコン") >= 0);
        jp.retype("pasok");
        CHECK(jp.index_of("パソコン") >= 0);
    }
    {
        Japanese jp("A");
        jp.type("tabema");
        CHECK_TEXTS(jp, 2, "食べま", "食べます");
        jp.retype("kyaha");
        CHECK(jp.index_of("伽") >= 0);
        CHECK(jp.index_of("木") < 0);
    }
    {
        Japanese jp("J");
        jp.type("hash");
        CHECK(jp.index_of("走る") >= 0);
        CHECK(jp.index_of("橋") >= 0 && jp.index_of("橋") < jp.index_of("は"));
        jp.retype("h");
        CHECK(jp.index_of("橋") >= 0);
    }
    {
        Japanese jp(nullptr);
        jp.type("nihongo");
        CHECK_TEXTS(jp, 1000, "にほんご", "ニホンゴ");
        jp.retype("kaw");
        CHECK_TEXTS(jp, 1000, "か", "カ");
        CHECK(jp.session.candidates().front().consumed_raw == 2);
        jp.retype("k");
        CHECK_TEXTS(jp, 1000, "k");
        jp.retype("-");
        CHECK_TEXTS(jp, 1000, "ー", "-");
    }
    {
        Japanese jp("J");
        jp.type("kawai");
        CHECK_TEXT(jp.pick("川"), "");
        CHECK_TEXT(jp.session.preedit(), "川い");
        CHECK_TEXTS(jp, 2, "い", "イ");
        CHECK(jp.session.backspace());
        CHECK_TEXT(jp.session.preedit(), "かわい");
        CHECK_TEXT(jp.session.raw(), "kawai");

        jp.retype("watashiha");
        CHECK_TEXT(jp.pick("私"), "");
        CHECK_TEXT(jp.pick("は"), "私は");
        CHECK(!jp.session.composing());

        jp.retype("kawai");
        jp.pick("川");
        CHECK_TEXT(jp.session.commit_raw(), "川i");
        CHECK(!jp.session.composing());
    }
    {
        Japanese jp("J");
        jp.type("hashi");
        CHECK_TEXT(jp.session.space(), "橋");
        jp.type("Hashi");
        CHECK_TEXT(jp.session.enter(), "Hashi");
        CHECK(!jp.session.input_letter('.').accepted);
    }
    {
        Japanese jp("J");
        jp.type(std::string(64, 'a'));
        CHECK(jp.session.raw().size() == 64);
        const std::string committed = jp.type("k");
        CHECK(!committed.empty());
        CHECK_TEXT(jp.session.raw(), "k");
    }

    Japanese jp("J");
    const std::string alphabet = "aiueokstnhmyrwshgzdbpjfv'-";
    unsigned state = 5;
    auto next = [&](size_t bound) {
        state = state * 1103515245u + 12345u;
        return static_cast<size_t>(state >> 16) % bound;
    };
    for (int round = 0; round < 6000; ++round) {
        switch (next(8)) {
        case 0: jp.session.backspace(); break;
        case 1: jp.move(static_cast<int>(next(7)) - 3); break;
        case 2: jp.erase_next(); break;
        case 3:
            if (!jp.session.candidates().empty()) jp.session.select(next(jp.session.candidates().size()));
            break;
        default: jp.session.input_letter(alphabet[next(alphabet.size())]); break;
        }
        CHECK(jp.caret() <= jp.session.preedit().size());
        if (next(200) == 0) jp.session.clear_composition();
    }
    return report();
}
