#include "support.h"

#include <algorithm>
#include <vector>

static std::string listing(MsimeSession *s) {
    std::string out;
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        out += msime_candidate_text(s, i);
        out += '/';
        out += msime_candidate_source(s, i);
        out += '/';
        out += msime_candidate_annotation(s, i);
        out += ';';
    }
    return out;
}

static int find(MsimeSession *s, const std::string &text) {
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (text == msime_candidate_text(s, i)) return i;
    }
    return -1;
}

static int submit(MsimeSession *s, const char *source, const char *text, int priority = 0) {
    return msime_submit_candidate(s, msime_composition_version(s), source, text, "note", priority);
}

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "external");
        MsimeSession *s = fixture.s;
        msime_set_option_by_key(s, "general.emoji_mixed_input", 1);

        CHECK(msime_submit_candidate(s, msime_composition_version(s), "cloud", "云端", "", 0) == 0);
        CHECK(msime_candidate_count(s) == 0);

        type_letters(s, "nihao");
        const std::string local = listing(s);
        const std::string top = msime_candidate_text(s, 0);
        const int count = msime_candidate_count(s);
        CHECK(submit(s, "cloud", "云端结果") == 1);
        CHECK(msime_candidate_text(s, 0) == top);
        CHECK(std::string(msime_candidate_text(s, 1)) == "云端结果");
        CHECK(std::string(msime_candidate_source(s, 1)) == "cloud");
        CHECK(std::string(msime_candidate_annotation(s, 1)) == "note");
        CHECK(msime_candidate_consumed(s, 1) == 5);
        CHECK(msime_candidate_count(s) == count + 1);

        const unsigned long long stale = msime_composition_version(s);
        msime_input_letter(s, 'a');
        CHECK(msime_composition_version(s) != stale);
        CHECK(find(s, "云端结果") == -1);
        CHECK(msime_submit_candidate(s, stale, "cloud", "过期", "", 0) == 0);
        CHECK(find(s, "过期") == -1);
        msime_backspace(s);
        CHECK(listing(s) == local);
        CHECK(msime_submit_candidate(s, stale, "cloud", "过期", "", 0) == 0);

        CHECK(submit(s, "cloud", "你好") == 1);
        CHECK(listing(s) == local);

        const char *builtin[] = {"quanpin",      "jianpin", "fuzzy",    "sentence", "prefix", "completion",
                                 "gridfiltered", "user",    "ninekey",  "english",  "raw",    "symbol",
                                 "emoji",        "kaomoji", "datetime", "phrase",   "vmode"};
        for (const char *source : builtin) CHECK(submit(s, source, "冒名") == 0);
        CHECK(submit(s, "", "空来源") == 0);
        CHECK(submit(s, "cloud", "") == 0);
        CHECK(msime_submit_candidate(s, msime_composition_version(s), nullptr, "x", "", 0) == 0);
        CHECK(msime_submit_candidate(s, msime_composition_version(s), "cloud", nullptr, "", 0) == 0);
        CHECK(listing(s) == local);

        struct Item {
            const char *source;
            const char *text;
            int placement;
        };
        std::vector<Item> items = {{"ai", "甲", 0}, {"cloud", "乙", 0}, {"translate", "丙", 1}, {"other", "乙", 0}};
        std::vector<int> order = {0, 1, 2, 3};
        std::string expected;
        int permutations = 0;
        do {
            msime_clear(s);
            type_letters(s, "nihao");
            for (int i : order) submit(s, items[i].source, items[i].text, items[i].placement);
            if (expected.empty()) expected = listing(s);
            CHECK(listing(s) == expected);
            ++permutations;
        } while (std::next_permutation(order.begin(), order.end()));
        CHECK(permutations == 24);
        CHECK(std::string(msime_candidate_text(s, 1)) == "乙");
        CHECK(std::string(msime_candidate_source(s, 1)) == "cloud");
        CHECK(std::string(msime_candidate_text(s, 2)) == "甲");
        CHECK(find(s, "丙") == 4);

        msime_clear(s);
        type_letters(s, "nihao");
        submit(s, "cloud", "先");
        submit(s, "cloud", "后");
        CHECK(find(s, "先") == -1);
        CHECK(find(s, "后") == 1);
        CHECK(msime_candidate_count(s) == std::min(96, count + 1));
        CHECK(msime_withdraw_candidate(s, msime_composition_version(s) - 1, "cloud") == 0);
        CHECK(msime_withdraw_candidate(s, msime_composition_version(s), "ai") == 0);
        CHECK(msime_withdraw_candidate(s, msime_composition_version(s), "cloud") == 1);
        CHECK(listing(s) == local);
        CHECK(submit(s, "cloud", "越界", 3) == 0);
        submit(s, "cloud", "先");

        const unsigned long long before_pin = msime_composition_version(s);
        CHECK(msime_pin_candidate(s, "拟好") == 1);
        CHECK(msime_composition_version(s) == before_pin);
        CHECK(find(s, "先") == 1);

        CHECK(std::string(msime_select(s, 1)) == "先");
        CHECK(msime_composing(s) == 0);
        CHECK(msime_candidate_count(s) == 0);
        const int words = msime_user_word_count(s);
        CHECK(words == 1);

        type_letters(s, "nihao");
        CHECK(find(s, "先") >= 0);
        CHECK(find(s, "后") == -1);

        for (int i = 0; i < 120; ++i) {
            const std::string source = "source" + std::to_string(i);
            submit(s, source.c_str(), ("批量" + std::to_string(i)).c_str());
        }
        CHECK(msime_candidate_count(s) == 96 + 1);
        CHECK(find(s, "先") >= 0);
        CHECK(std::string(msime_candidate_text(s, 0)) == "拟好");

        msime_clear(s);
        msime_set_option_by_key(s, "input.character_set", 1);
        type_letters(s, "nihao");
        CHECK(submit(s, "cloud", "国家") == 1);
        CHECK(std::string(msime_candidate_text(s, 1)) == "國家");
        CHECK(std::string(msime_select(s, 1)) == "國家");
        msime_set_option_by_key(s, "input.character_set", 0);

        type_letters(s, "nihao");
        submit(s, "cloud", "云端结果");
        msime_set_mode(s, 1);
        CHECK(find(s, "云端结果") == -1);
        msime_set_mode(s, 0);
        CHECK(find(s, "云端结果") == -1);
        msime_clear(s);

        msime_set_mode(s, 1);
        type_letters(s, "hel");
        CHECK(submit(s, "cloud", "云端结果") == 1);
        CHECK(find(s, "云端结果") == 1);
        msime_set_mode(s, 0);
        msime_clear(s);

        type_letters(s, "nihaoshijie");
        submit(s, "cloud", "整段");
        const int partial = find(s, "你好");
        CHECK(partial > 0);
        const unsigned long long before_partial = msime_composition_version(s);
        msime_select(s, partial);
        CHECK(msime_composition_version(s) != before_partial);
        CHECK(find(s, "整段") == -1);
    }
    return report();
}
