#include "support.h"

#include <string>
#include <vector>

static int find(MsimeSession *s, const std::string &text) {
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (text == msime_candidate_text(s, i)) return i;
    }
    return -1;
}

static int submit(MsimeSession *s, const char *source, const std::string &text, const std::string &annotation = "",
                  int placement = 0) {
    return msime_submit_candidate(s, msime_composition_version(s), source, text.c_str(), annotation.c_str(), placement);
}

static std::string source_of(MsimeSession *s, const std::string &text) {
    const int at = find(s, text);
    return at < 0 ? std::string() : msime_candidate_source(s, at);
}

static void retype(MsimeSession *s, const char *letters) {
    msime_clear(s);
    type_letters(s, letters);
}

static std::string choose(MsimeSession *s, const std::string &text) {
    const int at = find(s, text);
    CHECK(at >= 0);
    return at < 0 ? std::string() : msime_select(s, at);
}

static std::vector<std::string> head(MsimeSession *s, int count) {
    std::vector<std::string> out;
    for (int i = 0; i < count && i < msime_candidate_count(s); ++i) out.emplace_back(msime_candidate_text(s, i));
    return out;
}

static std::string joined(const std::vector<std::string> &words) {
    std::string out;
    for (const auto &word : words) out += (out.empty() ? "" : " ") + word;
    return out;
}

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "external_learning");
        MsimeSession *s = fixture.s;

        for (const char *source : {"cloud", "ai"}) {
            const std::string word = std::string("测试") + (source[0] == 'c' ? "云词" : "智词");
            retype(s, "nihao");
            CHECK(submit(s, source, word) == 1);
            CHECK(choose(s, word) == word);
            retype(s, "nihao");
            CHECK(source_of(s, word) == "user");
        }

        retype(s, "nihao");
        CHECK(submit(s, "translate", "别的来源") == 1);
        choose(s, "别的来源");
        retype(s, "nihao");
        CHECK(find(s, "别的来源") == -1);

        msime_set_option(s, 10, 0);
        retype(s, "nihao");
        CHECK(submit(s, "cloud", "不学这个") == 1);
        choose(s, "不学这个");
        retype(s, "nihao");
        CHECK(find(s, "不学这个") == -1);
        msime_set_option(s, 10, 1);

        msime_set_option(s, 13, 1);
        retype(s, "nihao");
        CHECK(submit(s, "ai", "繁體詞語") == 1);
        CHECK(choose(s, "繁體詞語") == "繁體詞語");
        retype(s, "nihao");
        CHECK(submit(s, "cloud", "乾隆") == 1);
        choose(s, "乾隆");
        msime_set_option(s, 13, 0);
        retype(s, "nihao");
        CHECK(source_of(s, "繁体词语") == "user");
        CHECK(find(s, "繁體詞語") == -1);
        CHECK(source_of(s, "乾隆") == "user");
        CHECK(find(s, "干隆") == -1);
    }
    {
        Fixture fixture(argc, argv, "external_promote");
        MsimeSession *s = fixture.s;

        retype(s, "shi");
        const std::vector<std::string> before = head(s, 6);
        CHECK(before.size() == 6);
        const std::string pool = joined({before[0], before[1], before[2], before[3]});
        const int count = msime_candidate_count(s);

        CHECK(submit(s, "jev", before[1], pool, 2) == 1);
        CHECK(head(s, 6) == before);
        CHECK(std::string(msime_candidate_annotation(s, 1)) == "Jev");

        CHECK(submit(s, "jev", before[3], pool, 2) == 1);
        CHECK(msime_candidate_count(s) == count);
        const std::vector<std::string> moved = {before[0], before[1], before[3], before[2], before[4], before[5]};
        CHECK(head(s, 6) == moved);
        CHECK(std::string(msime_candidate_annotation(s, 2)) == "Jev");

        CHECK(submit(s, "cloud", "云词") == 1);
        CHECK(std::string(msime_candidate_text(s, 0)) == before[0]);
        CHECK(find(s, before[3]) < find(s, before[2]));
        CHECK(msime_withdraw_candidate(s, msime_composition_version(s), "cloud") == 1);
        CHECK(head(s, 6) == moved);

        const std::string sparse = joined({before[0], before[2], before[4], before[5]});
        CHECK(submit(s, "jev", before[5], sparse, 2) == 1);
        const std::vector<std::string> spread = {before[0], before[1], before[2], before[3], before[5], before[4]};
        CHECK(head(s, 6) == spread);

        CHECK(submit(s, "jev", "不在列表", pool, 2) == 1);
        CHECK(head(s, 6) == before);

        CHECK(submit(s, "jev", before[3], pool, 2) == 1);
        const std::string original = source_of(s, before[3]);
        CHECK(original != "jev");
        CHECK(choose(s, before[3]) == before[3]);
        retype(s, "shi");
        CHECK(find(s, before[3]) >= 0 && find(s, before[3]) < 3);

        msime_set_option(s, 13, 1);
        retype(s, "toufa");
        const std::vector<std::string> shown = head(s, 4);
        CHECK(shown.size() == 4);
        CHECK(submit(s, "jev", shown[3], joined(shown), 2) == 1);
        CHECK(head(s, 4) == (std::vector<std::string>{shown[0], shown[1], shown[3], shown[2]}));
        msime_set_option(s, 13, 0);
        retype(s, "shi");

        const unsigned long long stale = msime_composition_version(s);
        msime_input_letter(s, 'a');
        CHECK(msime_submit_candidate(s, stale, "jev", before[1].c_str(), pool.c_str(), 2) == 0);
        CHECK(submit(s, "jev", before[1], pool, 3) == 0);
    }
    return report();
}
