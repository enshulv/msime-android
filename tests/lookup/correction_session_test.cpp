#include "support.h"

#include "msime/capi/correction.h"

#include <string>

namespace {

constexpr const char *kKinds[] = {"quanpin.autocorrect_transposition", "quanpin.autocorrect_neighbor",
                                  "quanpin.autocorrect_deletion", "quanpin.autocorrect_insertion"};

void enable(MsimeSession *s, bool transposition, bool neighbor, bool deletion, bool insertion) {
    const bool on[] = {transposition, neighbor, deletion, insertion};
    for (int i = 0; i < 4; ++i) CHECK(msime_set_option_by_key(s, kKinds[i], on[i] ? 1 : 0) == 1);
}

void type(MsimeSession *s, const std::string &input) {
    msime_clear(s);
    type_letters(s, input);
    std::printf("%s [%s] -> %s\n", input.c_str(), msime_preedit(s), join_candidates(s, 6).c_str());
}

std::string text_at(MsimeSession *s, int index) {
    return msime_candidate_text(s, index);
}

int index_of(MsimeSession *s, const std::string &text) {
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (text == msime_candidate_text(s, i)) return i;
    }
    return -1;
}

std::string snapshot(MsimeSession *s, const std::string &input) {
    type(s, input);
    std::string out = msime_preedit(s);
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        out += "|" + text_at(s, i) + "/" + msime_candidate_source(s, i) + "/" +
               std::to_string(msime_candidate_consumed(s, i)) + (msime_candidate_marked(s, i) ? "*" : "");
    }
    return out;
}

void first_choice(MsimeSession *s, const std::string &input, const std::string &text) {
    type(s, input);
    CHECK(msime_candidate_count(s) > 0 && text_at(s, 0) == text);
    CHECK(msime_candidate_count(s) > 0 && msime_candidate_marked(s, 0) == 1);
}

void rows_of_the_specification(MsimeSession *s) {
    enable(s, true, false, false, false);
    first_choice(s, "sahng", "上");
    first_choice(s, "zhognguo", "中国");
    first_choice(s, "nihoa", "你好");

    enable(s, false, true, false, false);
    first_choice(s, "shabg", "上");

    enable(s, false, false, true, false);
    type(s, "shng");
    const int shang = index_of(s, "上");
    CHECK(shang >= 0 && msime_candidate_marked(s, shang) == 1);
    CHECK(shang > 0 && std::string(msime_candidate_source(s, 0)) == "jianpin");
    CHECK(index_of(s, "生") > shang);

    enable(s, false, false, false, true);
    first_choice(s, "sjhang", "上");

    enable(s, true, true, false, false);
    type(s, "gau");
    CHECK(index_of(s, "挂") >= 0);
    CHECK(index_of(s, "该") > index_of(s, "挂"));
}

void jianpin_words_stay_ahead_for_consonant_strings(MsimeSession *s) {
    enable(s, false, true, false, false);
    type(s, "bqng");
    CHECK(index_of(s, "并且能够") == 0);
    CHECK(msime_candidate_count(s) > 0 && msime_candidate_marked(s, 0) == 0);
    CHECK(index_of(s, "帮") > 0);
}

void selecting_consumes_the_typed_letters_and_learns_the_corrected_reading(MsimeSession *s) {
    enable(s, false, false, true, false);
    type(s, "zhngguo");
    CHECK(text_at(s, 0) == "中国");
    CHECK(std::string(msime_preedit(s)) == "zhng guo");
    CHECK(std::string(msime_select(s, 0)) == "中国");
    CHECK(msime_composing(s) == 0);
    CHECK(msime_user_word_count(s) == 1);
    if (msime_user_word_count(s) == 1) {
        CHECK(std::string(msime_user_word_key(s, 0)) == "zhong'guo");
        CHECK(std::string(msime_user_word_text(s, 0)) == "中国");
        msime_user_remove_word(s, "中国");
    }

    type(s, "zhngguo");
    const int prefix = index_of(s, "中");
    CHECK(prefix > 0);
    if (prefix > 0) {
        CHECK(msime_candidate_marked(s, prefix) == 0);
        CHECK(msime_candidate_consumed(s, prefix) == 4);
        CHECK(std::string(msime_select(s, prefix)) == "中");
        CHECK(std::string(msime_raw(s)) == "guo");
    }
    msime_user_remove_word(s, "中");
}

void marker_switch_only_hides_the_mark(MsimeSession *s) {
    enable(s, true, false, false, false);
    CHECK(msime_set_option_by_key(s, "quanpin.autocorrect_marker", 0) == 1);
    type(s, "sahng");
    CHECK(text_at(s, 0) == "上");
    CHECK(msime_candidate_marked(s, 0) == 0);
    CHECK(msime_set_option_by_key(s, "quanpin.autocorrect_marker", 1) == 1);
}

void legal_input_is_untouched(MsimeSession *s) {
    for (const char *input : {"zheg", "fangan", "ywen", "sshang", "xi'an", "nihao"}) {
        enable(s, false, false, false, false);
        const std::string off = snapshot(s, input);
        enable(s, true, true, true, true);
        CHECK(snapshot(s, input) == off);
    }
}

void all_off_offers_nothing_corrected(MsimeSession *s) {
    enable(s, false, false, false, false);
    for (const char *input : {"sahng", "shabg", "zhngguo"}) {
        type(s, input);
        for (int i = 0; i < msime_candidate_count(s); ++i) {
            CHECK(std::string(msime_candidate_source(s, i)) != "correction");
            CHECK(msime_candidate_marked(s, i) == 0);
        }
    }
}

void umlaut_spellings_are_marked_only_with_transposition_or_neighbor(MsimeSession *s) {
    enable(s, false, false, false, false);
    type(s, "nue");
    CHECK(msime_candidate_count(s) > 0 && text_at(s, 0) == "虐");
    CHECK(msime_candidate_marked(s, 0) == 0);
    enable(s, false, false, true, true);
    type(s, "nue");
    CHECK(msime_candidate_marked(s, 0) == 0);
    enable(s, false, true, false, false);
    first_choice(s, "nue", "虐");
    type(s, "nve");
    CHECK(msime_candidate_marked(s, 0) == 0);
}

void long_corrected_input_still_gets_a_sentence(MsimeSession *s) {
    enable(s, true, false, false, false);
    type(s, "woxaingni");
    CHECK(msime_candidate_count(s) > 0 && text_at(s, 0) == "我想你");
    CHECK(msime_candidate_consumed(s, 0) == 9);
}

void shuangpin_is_not_corrected(MsimeSession *s) {
    enable(s, true, true, true, true);
    msime_set_scheme(s, 1);
    type(s, "sahng");
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        CHECK(std::string(msime_candidate_source(s, i)) != "correction");
    }
    msime_set_scheme(s, 0);
}

} // namespace

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "correction_session");
        MsimeSession *s = fixture.s;
        msime_set_option(s, 10, 0);
        rows_of_the_specification(s);
        jianpin_words_stay_ahead_for_consonant_strings(s);
        marker_switch_only_hides_the_mark(s);
        legal_input_is_untouched(s);
        all_off_offers_nothing_corrected(s);
        umlaut_spellings_are_marked_only_with_transposition_or_neighbor(s);
        long_corrected_input_still_gets_a_sentence(s);
        shuangpin_is_not_corrected(s);
        msime_set_option(s, 10, 1);
        selecting_consumes_the_typed_letters_and_learns_the_corrected_reading(s);
    }
    return report();
}
