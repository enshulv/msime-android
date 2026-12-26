#include "support.h"

#include "msime/capi/english.h"
#include "msime/capi/japanese.h"

#include <string>

namespace {

int index_of(MsimeSession *s, const std::string &text) {
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (text == msime_candidate_text(s, i)) return i;
    }
    return -1;
}

void choose_first_part(MsimeSession *s) {
    msime_clear(s);
    type_letters(s, "kawai");
    CHECK(std::string(msime_select(s, index_of(s, "川"))).empty());
    CHECK(msime_composing(s) == 1);
}

} // namespace

int main() {
    MsimeSession *s = msime_create();
    CHECK(msime_load_japanese_dict(s, (std::string(MSIME_JAPANESE_FIXTURES) + "/J.dat").c_str()) == 1);
    msime_set_mode(s, 2);

    choose_first_part(s);
    const std::string rest = msime_candidate_text(s, 0);
    CHECK(std::string(msime_finish(s)) == "川" + rest);
    CHECK(msime_composing(s) == 0);

    type_letters(s, "kaw");
    const std::string completion = msime_candidate_text(s, 0);
    CHECK(std::string(msime_finish(s)) == completion);
    CHECK(msime_composing(s) == 0);

    choose_first_part(s);
    CHECK(msime_move_caret(s, -1) == 1);
    CHECK(msime_delete_forward(s) == 1);
    CHECK(msime_composing(s) == 0);
    CHECK(std::string(msime_key_commit(s)) == "川");

    choose_first_part(s);
    CHECK(std::string(msime_key_commit(s)).empty());
    msime_clear(s);
    type_letters(s, "kawa");
    CHECK(msime_move_caret(s, -1) == 1);
    CHECK(msime_delete_forward(s) == 1);
    CHECK(msime_composing(s) == 1);
    CHECK(std::string(msime_key_commit(s)).empty());

    MsimeSession *plain = msime_create();
    msime_set_mode(plain, 2);
    for (const int left : {1, 3, 9}) {
        msime_clear(plain);
        type_letters(plain, "sakana");
        CHECK(msime_move_caret(plain, -left) == 1);
        CHECK(std::string(msime_finish(plain)) == "さかな");
        CHECK(msime_composing(plain) == 0);
    }
    type_letters(plain, "kaw");
    CHECK(std::string(msime_finish(plain)) == "かw");
    msime_destroy(plain);

    msime_destroy(s);
    return report();
}
