#include "support.h"

#include "msime/capi/japanese.h"
#include "msime/capi/punctuation.h"

#include <string>

int main() {
    MsimeSession *s = msime_create();
    CHECK(msime_load_japanese_dict(s, "/nonexistent") == 0);
    CHECK(msime_load_japanese_dict(s, (std::string(MSIME_JAPANESE_FIXTURES) + "/J.dat").c_str()) == 1);
    msime_set_mode(s, 2);
    type_letters(s, "hashi");
    CHECK(has_candidate(s, "橋"));
    CHECK(msime_load_japanese_dict(s, "") == 0);
    CHECK(!has_candidate(s, "橋"));
    CHECK(has_candidate(s, "はし"));
    msime_clear(s);
    msime_set_mode(s, 0);
    CHECK(msime_load_japanese_dict(s, (std::string(MSIME_JAPANESE_FIXTURES) + "/J.dat").c_str()) == 1);
    CHECK(msime_move_caret(s, -1) == 0);
    msime_set_mode(s, 2);
    CHECK(std::string(msime_punctuation(s, ',')) == "、");
    CHECK(msime_set_option_by_key(s, "input.paired_punctuation", 1) == 1);
    CHECK(std::string(msime_closing_pair(s, '[')) == "」");
    CHECK(std::string(msime_closing_pair(s, '<')).empty());
    CHECK(std::string(msime_commit_japanese(s, 0)).empty());

    type_letters(s, "hashi");
    CHECK(has_candidate(s, "橋"));
    CHECK(msime_caret(s) == static_cast<int>(std::string("はし").size()));
    CHECK(msime_move_caret(s, -1) == 1);
    CHECK(msime_caret(s) == static_cast<int>(std::string("は").size()));
    CHECK(msime_candidate_caret(s) == msime_caret(s));
    CHECK(msime_delete_forward(s) == 1);
    CHECK(std::string(msime_preedit(s)) == "は");

    const std::string forms[] = {"がっぱw", "ガッパw", "ｶﾞｯﾊﾟw", "ｇａｐｐａｗ"};
    for (int form = 0; form < 4; ++form) {
        msime_clear(s);
        type_letters(s, "gappaw");
        CHECK(std::string(msime_commit_japanese(s, form)) == forms[form]);
        CHECK(msime_composing(s) == 0);
    }
    type_letters(s, "ga");
    CHECK(std::string(msime_commit_japanese(s, 4)).empty());
    CHECK(msime_composing(s) == 1);

    msime_clear(s);
    CHECK(msime_set_option_by_key(s, "input.japanese_candidate_style", 0) == 1);
    type_letters(s, "kitte");
    CHECK(std::string(msime_preedit(s)) == "きって");
    CHECK(std::string(msime_candidate_preedit(s)) == "kitte");
    msime_destroy(s);
    return report();
}
