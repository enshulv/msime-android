#include "support.h"

#include "msime/capi/punctuation.h"

struct Edit {
    std::string replaces;
    std::string insert;
    std::string closing;
    bool moves_right;
};

static Edit edit_of(MsimeSession *s) {
    return {msime_edit_replaces(s), msime_edit_insert(s), msime_edit_closing(s), msime_edit_moves_right(s) != 0};
}

static Edit press(MsimeSession *s, char key, const char *before = nullptr, const char *after = nullptr,
                  unsigned long long now = 1000) {
    CHECK(msime_punctuation_press(s, key, before, after, 0, now) == 1);
    return edit_of(s);
}

static void set(MsimeSession *s, const char *key, int value) {
    CHECK(msime_set_option_by_key(s, key, value) == 1);
}

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "punctuation_wiring");
        MsimeSession *s = fixture.s;

        type_letters(s, "nihao");
        CHECK(press(s, ',').insert == "你好，");
        CHECK(msime_composing(s) == 0);
        CHECK(msime_candidate_count(s) == 0);

        set(s, "input.punctuation_lock", 2);
        type_letters(s, "nihao");
        CHECK(press(s, ',').insert == "你好,");
        set(s, "input.punctuation_lock", 0);

        set(s, "input.enumeration_comma_backslash", 0);
        set(s, "input.enumeration_comma_slash", 0);
        CHECK(press(s, '\\').insert == "、");
        set(s, "input.enumeration_comma_backslash", 1);
        set(s, "input.enumeration_comma_slash", 1);

        type_letters(s, "xi");
        CHECK(press(s, '\'').insert.empty());
        CHECK(std::string(msime_raw(s)) == "xi'");
        msime_clear(s);

        type_letters(s, "v1");
        CHECK(press(s, '+').insert.empty());
        CHECK(press(s, '(').insert.empty());
        CHECK(std::string(msime_raw(s)) == "v1+(");
        msime_clear(s);

        msime_set_scheme(s, 1);
        msime_set_shuangpin(s, 3);
        type_letters(s, "x");
        CHECK(press(s, ';').insert.empty());
        CHECK(std::string(msime_raw(s)) == "x;");
        msime_clear(s);
        msime_set_shuangpin(s, 0);
        msime_set_scheme(s, 0);

        set(s, "input.smart_punctuation_direct_digit", 1);
        set(s, "input.smart_punctuation_direct_letter", 1);
        type_letters(s, "nihao");
        CHECK(press(s, '.', "1").insert == "你好。");
        msime_input_letter(s, 'A');
        CHECK(press(s, ':', "中").insert == "A:");
        CHECK(press(s, '.', "3").insert == ".");
        set(s, "input.smart_punctuation_direct_digit", 0);
        set(s, "input.smart_punctuation_direct_letter", 0);
    }
    {
        Fixture fixture(argc, argv, "punctuation_wiring_records");
        MsimeSession *s = fixture.s;

        const Edit open = press(s, '(');
        CHECK(open.insert == "（" && open.closing == "）");
        CHECK(press(s, ')', "（", "）").moves_right);

        press(s, '(');
        msime_backspace(s);
        CHECK(!press(s, ')', "", "）").moves_right);
        press(s, '(');
        msime_punctuation_forget_pairs(s);
        CHECK(!press(s, ')', "", "）").moves_right);
        press(s, '(');
        msime_set_scheme(s, 1);
        CHECK(!press(s, ')', "", "）").moves_right);
        msime_set_scheme(s, 0);
        press(s, '(');
        msime_set_mode(s, 1);
        msime_set_mode(s, 0);
        CHECK(!press(s, ')', "", "）").moves_right);

        set(s, "android.full_width", 1);
        const Edit brace = press(s, '{');
        CHECK(brace.insert == "｛" && brace.closing == "｝");
        CHECK(press(s, '}', "｛", "｝").moves_right);
        CHECK(press(s, '~').insert == "～");
        CHECK(press(s, ',').insert == "，");
        set(s, "android.full_width", 0);
    }
    {
        Fixture fixture(argc, argv, "punctuation_wiring_space");
        MsimeSession *s = fixture.s;
        set(s, "input.smart_punctuation_repeat_to_chinese", 1);

        press(s, ',', "你好");
        CHECK(msime_punctuation_space(s, "你好，", 0, 1500) == 1);
        CHECK(edit_of(s).replaces == "，" && edit_of(s).insert == ",");
        const Edit back = press(s, ',', "你好,", nullptr, 2000);
        CHECK(back.replaces == "," && back.insert == "，");
        CHECK(msime_punctuation_space(s, "你好，", 0, 2100) == 0);
        CHECK(edit_of(s).insert.empty());

        press(s, ',', "");
        msime_input_letter(s, 'a');
        CHECK(msime_punctuation_space(s, "，", 0, 3000) == 0);
        msime_clear(s);
        press(s, ',', "");
        msime_punctuation_interrupt(s);
        CHECK(msime_punctuation_space(s, "，", 0, 3000) == 0);
        press(s, ',', "");
        type_letters(s, "ni");
        CHECK(msime_punctuation_space(s, "，", 0, 3000) == 0);
        msime_select(s, 0);
        CHECK(msime_punctuation_space(s, "，", 0, 3000) == 0);
        CHECK(msime_punctuation_press(nullptr, ',', nullptr, nullptr, 0, 0) == 0);
        CHECK(msime_punctuation_space(nullptr, nullptr, 0, 0) == 0);
    }
    return report();
}
