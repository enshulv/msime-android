#include "mode_support.h"

namespace {

int entry_of(MsimeSession *s, const std::string &label) {
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (std::string(msime_candidate_source(s, i)) == "datemenu" && label == msime_candidate_annotation(s, i)) {
            return i;
        }
    }
    return -1;
}

int offer_entry(MsimeSession *s, const std::string &keys, const char *label) {
    enter_keys(s, keys);
    return entry_of(s, label);
}

} // namespace

int main(int argc, char **argv) {
    Fixture fixture(argc, argv, "date_menu");
    MsimeSession *s = fixture.s;
    msime_set_fixed_time(s, 2026, 12, 24, 14, 5, 9, 4);
    CHECK(msime_set_option_by_key(s, "utility.date_time_menu", 1) == 1);

    enter_keys(s, "riqi");
    const std::vector<std::string> before = texts(s);

    int entry = offer_entry(s, "riqi", "日期");
    CHECK(entry >= 0);
    const std::string typed = msime_preedit(s);
    CHECK(std::string(msime_select(s, entry)).empty());
    CHECK(msime_composing(s) == 1);
    CHECK(msime_candidate_count(s) >= 17);
    CHECK(std::string(msime_candidate_text(s, 0)) == "2026年12月24日");
    CHECK(std::string(msime_candidate_text(s, 1)) == "2026-12-24");
    CHECK(std::string(msime_candidate_source(s, 0)) == "datetime");
    CHECK(std::string(msime_preedit(s)) == typed);

    CHECK(msime_backspace(s) == 1);
    CHECK(texts(s) == before);

    entry = offer_entry(s, "riqi", "日期");
    msime_select(s, entry);
    CHECK(std::string(msime_space(s)) == "2026年12月24日");
    CHECK(msime_composing(s) == 0);

    entry = offer_entry(s, "sj", "时间");
    msime_select(s, entry);
    CHECK(std::string(msime_select(s, 1)) == "14:05:09");
    CHECK(msime_composing(s) == 0);

    entry = offer_entry(s, "xq", "星期");
    msime_select(s, entry);
    CHECK(std::string(msime_candidate_text(s, 0)) == "星期四");
    msime_input_letter(s, 'i');
    CHECK(std::string(msime_candidate_source(s, 0)) != "datetime");

    entry = offer_entry(s, "rqsj", "日期时间");
    msime_select(s, entry);
    CHECK(std::string(msime_candidate_text(s, 0)) == "2026年12月24日14:05:09");

    entry = offer_entry(s, "riqi", "日期");
    const std::string listed = msime_candidate_text(s, entry);
    CHECK(listed == "📅日期");
    CHECK(msime_pin_candidate(s, listed.c_str()) == 0);
    CHECK(msime_delete_candidate(s, listed.c_str()) == 0);
    CHECK(msime_user_word_count(s) == 0);
    CHECK(texts(s) == before);
    CHECK(std::string(msime_select(s, entry)).empty());
    CHECK(std::string(msime_select(s, 1)) == "2026-12-24");
    CHECK(msime_user_word_count(s) == 0);

    enter_keys(s, "riqi");
    const std::vector<std::string> chosen = texts(s);
    CHECK(chosen.size() == before.size());
    CHECK(chosen[1] == "2026-12-24");
    CHECK(msime_submit_candidate(s, msime_composition_version(s), "datemenu", "📅日期", "日期", 0) == 0);
    CHECK(texts(s) == chosen);

    return report();
}
