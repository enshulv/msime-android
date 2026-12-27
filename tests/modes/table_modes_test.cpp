#include "mode_support.h"

#include <algorithm>

namespace {

void enable(MsimeSession *s) {
    for (const char *key : {"utility.emoji_mode", "utility.kaomoji_mode"}) {
        CHECK(msime_set_option_by_key(s, key, 1) == 1);
    }
}

std::string source_of(MsimeSession *s, int index) {
    return msime_candidate_source(s, index);
}

void defaults(MsimeSession *s) {
    for (const char *keys : {"Exl", "Mhx"}) {
        enter_keys(s, keys);
        CHECK(!by_mode(s));
    }
    enter_keys(s, "E");
    CHECK(msime_candidate_count(s) > 0 && std::string(msime_candidate_text(s, 0)) == "E");
    CHECK(std::string(msime_available_modes(s)) == "VKTUSY");
}

void emoji(MsimeSession *s) {
    for (const char *keys : {"Exiaolian", "Exl", "Elaugh"}) CHECK_PREFIX(s, keys, "😀");
    CHECK_PREFIX(s, "Ekiss", "😘");
    enter_keys(s, "Exl");
    CHECK(msime_candidate_count(s) <= 10);
    CHECK(source_of(s, 0) == "emoji");
    CHECK(std::string(msime_preedit(s)) == "Exl");
    CHECK_LIST(s, "Eqqqqq");
    CHECK(std::string(msime_space(s)) == "Eqqqqq");
    msime_set_scheme(s, 1);
    CHECK_PREFIX(s, "Exnlm", "😀");
    msime_set_scheme(s, 0);
}

void kaomoji(MsimeSession *s) {
    CHECK_PREFIX(s, "Mhaixiu", "(*/ω＼*)");
    enter_keys(s, "Mhaixiu");
    CHECK(msime_candidate_count(s) <= 10);
    CHECK_PREFIX(s, "Mhx", "(*/ω＼*)");
    CHECK_PREFIX(s, "Mhappy", "(´▽`ʃ♡ƪ)");
    CHECK(source_of(s, 0) == "kaomoji");
    msime_set_scheme(s, 1);
    CHECK_PREFIX(s, "Mhdxq", "(*/ω＼*)");
    msime_set_scheme(s, 0);
}

void symbols(MsimeSession *s) {
    CHECK_PREFIX(s, "Sxl", "α", "β", "γ");
    CHECK_PREFIX(s, "SXL", "α", "β", "γ");
    CHECK_PREFIX(s, "Salpha", "α");
    CHECK_PREFIX(s, "Sarrowr", "→");
    CHECK_PREFIX(s, "Sszq", "⓪", "①", "②");
    CHECK_PREFIX(s, "Syi", "一", "壹");
    CHECK_PREFIX(s, "Sxld", "Α", "Β", "Γ");
    CHECK_PREFIX(s, "Ssx", "＋", "－", "×");
    CHECK_PREFIX(s, "Sszh", "⑴", "⑵", "⑶");
    CHECK_PREFIX(s, "Slmd", "Ⅰ", "Ⅱ", "Ⅲ");
    CHECK_PREFIX(s, "Sjt", "→", "↑", "↓");
    CHECK_PREFIX(s, "Sdw", "Å", "℃", "％");
    CHECK_PREFIX(s, "Shb", "￥", "¥", "¤");
    enter_keys(s, "Ss");
    CHECK(msime_candidate_count(s) == 200);
    CHECK(source_of(s, 0) == "symbol");
    CHECK_LIST(s, "Sqqqq");
    msime_set_scheme(s, 1);
    CHECK_PREFIX(s, "Slq", "六");
    enter_keys(s, "Ssj");
    int time_group = -1;
    int three = -1;
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        const std::string text = msime_candidate_text(s, i);
        if (text == "㍘" && time_group < 0) time_group = i;
        if (text == "三" && three < 0) three = i;
    }
    CHECK(time_group == 0);
    CHECK(three > time_group);
    msime_set_scheme(s, 0);
}

void radicals(MsimeSession *s) {
    CHECK_PREFIX(s, "Uririri", "晶");
    CHECK(std::string(msime_space(s)) == "晶");
    CHECK_PREFIX(s, "Uririri", "晶");
    CHECK(std::string(msime_candidate_annotation(s, 0)) == "jīng");
    CHECK(source_of(s, 0) == "radical");
    CHECK_PREFIX(s, "Ukoukoukou", "品");
    CHECK_PREFIX(s, "Unvzi", "好");
    CHECK_PREFIX(s, "Umumu", "相", "林");
    CHECK(has_candidate(s, "森"));
    CHECK_PREFIX(s, "Umulin", "森");
    enter_keys(s, "Urir");
    CHECK(has_candidate(s, "晶"));
    CHECK(msime_candidate_count(s) <= 50);
    CHECK_LIST(s, "Uzzzz");
    msime_set_scheme(s, 1);
    CHECK_PREFIX(s, "Ukzkzkz", "品");
    enter_keys(s, "Ukzkzk");
    CHECK(has_candidate(s, "品"));
    CHECK_PREFIX(s, "Uririri", "晶");
    enter_keys(s, "Ush");
    const std::vector<std::string> both = texts(s);
    const auto place = [&both](const char *wanted) {
        return std::find(both.begin(), both.end(), wanted) - both.begin();
    };
    CHECK(place("颡") < static_cast<long>(both.size()) && place("载") < static_cast<long>(both.size()));
    CHECK(place("颡") < place("载"));
    msime_clear(s);
    msime_input_letter(s, 'U');
    CHECK(msime_input_letter(s, ';') == 0);
    msime_set_shuangpin(s, 3);
    msime_clear(s);
    msime_input_letter(s, 'U');
    CHECK(msime_input_letter(s, ';') == 1);
    msime_clear(s);
    msime_input_letter(s, 'S');
    CHECK(msime_input_letter(s, ';') == 1);
    msime_set_shuangpin(s, 0);
    msime_set_scheme(s, 0);
}

void selection(MsimeSession *s) {
    enter_keys(s, "Sxl");
    CHECK(msime_input_digit(s, '2') == 1);
    CHECK(std::string(msime_key_commit(s)) == "β");
    CHECK(msime_composing(s) == 0);
    enter_keys(s, "Sxl");
    CHECK(std::string(msime_enter(s)) == "Sxl");
    msime_set_option(s, 13, 1);
    CHECK_PREFIX(s, "Syi", "一", "壹");
    msime_set_option(s, 13, 0);
}

} // namespace

int main(int argc, char **argv) {
    Fixture fixture(argc, argv, "table_modes");
    MsimeSession *s = fixture.s;
    defaults(s);
    enable(s);
    emoji(s);
    kaomoji(s);
    symbols(s);
    radicals(s);
    selection(s);
    return report();
}
