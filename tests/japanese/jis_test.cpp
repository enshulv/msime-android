#include "support.h"

#include "msime/capi/japanese.h"

#include <initializer_list>
#include <string>

namespace {

struct Jis {
    MsimeSession *s = msime_create();

    Jis() {
        msime_set_mode(s, 2);
        CHECK(msime_set_option_by_key(s, "input.japanese_schema", 1) == 1);
    }
    ~Jis() { msime_destroy(s); }

    std::string type(std::initializer_list<const char *> keys) {
        std::string committed;
        for (const char *key : keys) {
            CHECK(msime_input_kana(s, key) == 1);
            committed += msime_key_commit(s);
        }
        return committed;
    }

    std::string preedit() const { return msime_preedit(s); }
};

} // namespace

int main() {
    {
        Jis jis;
        CHECK(jis.type({"ち", "た"}).empty());
        CHECK(jis.preedit() == "ちた");
        msime_clear(jis.s);
        jis.type(
            {"ぬ", "ぁ", "ん", "あ", "っ", "た", "し", "ゃ", "ー", "を", "ゔ", "じ", "ぢ", "や", "ゆ", "よ", "お"});
        CHECK(jis.preedit() == "ぬぁんあったしゃーをゔじぢやゆよお");
    }
    {
        Jis jis;
        jis.type({"た", "゛", "は", "゜", "ほ", "゛", "う", "゛"});
        CHECK(jis.preedit() == "だぱぼゔ");
        msime_clear(jis.s);
        CHECK(jis.type({"ち", "゜"}) == "ち゜");
        CHECK(msime_composing(jis.s) == 0);
        CHECK(jis.type({"゛"}) == "゛");
        CHECK(jis.type({"か", "゛", "゛"}) == "が゛");
    }
    {
        Jis jis;
        jis.type({"は", "た"});
        CHECK(msime_move_caret(jis.s, -1) == 1);
        jis.type({"゛"});
        CHECK(jis.preedit() == "ばた");
        CHECK(msime_caret(jis.s) == static_cast<int>(std::string("ば").size()));
        jis.type({"ん"});
        CHECK(jis.preedit() == "ばんた");
    }
    {
        Jis jis;
        CHECK(msime_set_option_by_key(jis.s, "input.japanese_inline_style", 0) == 1);
        CHECK(msime_set_option_by_key(jis.s, "input.japanese_candidate_style", 0) == 1);
        CHECK(msime_set_option_by_key(jis.s, "input.japanese_edit_by_kana", 0) == 1);
        jis.type({"し", "ゃ"});
        CHECK(jis.preedit() == "しゃ");
        CHECK(std::string(msime_candidate_preedit(jis.s)) == "しゃ");
        CHECK(msime_backspace(jis.s) == 1);
        CHECK(jis.preedit() == "し");
        CHECK(std::string(msime_commit_raw(jis.s)) == "し");
        jis.type({"き", "て"});
        CHECK(std::string(msime_enter(jis.s)) == "きて");
        CHECK(msime_composing(jis.s) == 0);
    }
    {
        Jis jis;
        CHECK(msime_load_japanese_dict(jis.s, (std::string(MSIME_JAPANESE_FIXTURES) + "/J.dat").c_str()) == 1);
        jis.type({"は", "し"});
        CHECK(has_candidate(jis.s, "橋"));
        CHECK(msime_input_kana(jis.s, "、") == 0);
        CHECK(msime_input_kana(jis.s, "a") == 0);
        msime_clear(jis.s);
        CHECK(msime_set_option_by_key(jis.s, "input.japanese_schema", 0) == 1);
        CHECK(msime_input_kana(jis.s, "か") == 0);
        msime_set_mode(jis.s, 0);
        CHECK(msime_set_option_by_key(jis.s, "input.japanese_schema", 1) == 1);
        CHECK(msime_input_kana(jis.s, "か") == 0);
    }
    return report();
}
