#include "language_support.h"
#include "lookup/touch_sentence.h"
#include "msime/capi/language_model.h"
#include "msime/capi/scheme.h"
#include "msime/resources/language_model.h"
#include "support.h"

#include <map>
#include <string>
#include <utility>

namespace {

std::string top(MsimeSession *s) {
    return msime_candidate_count(s) > 0 ? msime_candidate_text(s, 0) : "";
}

std::string typed(MsimeSession *s, const std::string &keys, int slipped_at = -1, char near = 0, int odds = 0) {
    msime_clear(s);
    for (size_t i = 0; i < keys.size(); ++i) {
        if (static_cast<int>(i) == slipped_at) msime_land_next_letter(s, near, odds);
        msime_input_letter(s, keys[i]);
    }
    return top(s);
}

std::string typed_near(MsimeSession *s, const std::string &keys, const std::map<size_t, char> &near) {
    msime_clear(s);
    for (size_t i = 0; i < keys.size(); ++i) {
        const auto found = near.find(i);
        msime_land_next_letter(s, found == near.end() ? keys[i] : found->second, found == near.end() ? 0 : 100);
        msime_input_letter(s, keys[i]);
    }
    return top(s);
}

std::string listed(MsimeSession *s, const std::string &keys, char near) {
    msime_clear(s);
    for (const char key : keys) {
        if (near) msime_land_next_letter(s, near, 100);
        msime_input_letter(s, key);
    }
    std::string out;
    for (int i = 0; i < msime_candidate_count(s); ++i) out += std::string(msime_candidate_text(s, i)) + ' ';
    return out;
}

int first_as_typed(MsimeSession *s) {
    const int whole = static_cast<int>(std::string(msime_raw(s)).size());
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (msime_candidate_consumed(s, i) == whole && std::string(msime_candidate_source(s, i)) != "correction")
            return i;
    }
    return -1;
}

void correct_with(MsimeSession *s, int on) {
    CHECK(msime_set_option_by_key(s, "quanpin.autocorrect_neighbor", on) == 1);
}

int clock_calls_in_time = 0;
int clock_calls = 0;

std::chrono::steady_clock::time_point expiring_clock() {
    const bool late = ++clock_calls > clock_calls_in_time;
    return std::chrono::steady_clock::time_point(std::chrono::seconds(late ? 1000 : 1));
}

void a_key_is_only_swapped_while_the_model_scores_every_reading(const std::string &dict_dir) {
    msime::Dictionary dict;
    CHECK(dict.load(dict_dir + "/pinyin.msd"));
    msime::LanguageModel model;
    const std::string path = build_model("expiring", {{{"测试", -2.0}, {"一下", -2.0}}, {}});
    CHECK(model.load(path));
    std::remove(path.c_str());
    msime::DecodeOptions options;
    options.correction.neighbor = true;
    options.model = &model;
    options.clock = expiring_clock;

    int cut_short = 0;
    bool finished = false;
    for (clock_calls_in_time = 1; !finished && clock_calls_in_time < 100000; ++clock_calls_in_time) {
        clock_calls = 0;
        const auto row = msime::neighbouring_key_sentence("cesjiyixia", {}, dict, options);
        finished = clock_calls <= clock_calls_in_time;
        if (!finished) ++cut_short;
        CHECK(finished ? row && row->text == "测试一下" : !row);
    }
    CHECK(finished);
    CHECK(cut_short > 0);
}

void a_word_correction_that_drops_a_letter_leaves_the_sentence_open(const std::string &dict_dir) {
    msime::Dictionary dict;
    CHECK(dict.load(dict_dir + "/pinyin.msd"));
    msime::DecodeOptions options;
    options.correction.neighbor = true;
    msime::Candidate corrected;
    corrected.text = "策急一下";
    corrected.source = msime::Source::Correction;
    corrected.key = "ce'ji'yi'xia";
    const auto row = msime::neighbouring_key_sentence("cesjiyixia", {corrected}, dict, options);
    CHECK(row && row->text == "测试一下");
    corrected.key = "ce'shi'ji'yi'xia";
    CHECK(!msime::neighbouring_key_sentence("cesjiyixia", {corrected}, dict, options));
}

} // namespace

int main(int argc, char **argv) {
    Fixture fixture(argc, argv, "neighbouring_key_sentence");
    stop_sentence_clock(fixture.s);
    MsimeSession *s = fixture.s;
    a_key_is_only_swapped_while_the_model_scores_every_reading(fixture.dict_dir);
    a_word_correction_that_drops_a_letter_leaves_the_sentence_open(fixture.dict_dir);
    correct_with(s, 1);

    CHECK(typed(s, "cesjiyixia") == "测试一下");
    CHECK(std::string(msime_raw(s)) == "cesjiyixia");
    CHECK(msime_candidate_consumed(s, 0) == 10);
    CHECK(typed(s, "cesjiyixia", 3, 'h', 100) == "测试一下");

    CHECK(typed_near(s, "cesjiyixoa", {{3, 'h'}, {8, 'i'}}) == "测试一下");
    CHECK(typed(s, "cesjiyixoa") != "测试一下");

    msime_clear(s);
    type_letters(s, "cesjiyixiaq");
    CHECK(msime_backspace(s) == 1);
    CHECK(top(s) == "测试一下");

    for (const char *keys : {"ceshiyixia", "womenmingtianzaoshang", "nihao", "womt", "qingkeso", "guominsho"}) {
        correct_with(s, 0);
        const std::string plain = typed(s, keys);
        correct_with(s, 1);
        CHECK(typed(s, keys) == plain);
    }

    CHECK(msime_set_option_by_key(s, "quanpin.autocorrect_transposition", 1) == 1);
    CHECK(msime_set_option_by_key(s, "quanpin.autocorrect_deletion", 1) == 1);
    CHECK(msime_set_option_by_key(s, "quanpin.autocorrect_insertion", 1) == 1);
    const std::pair<const char *, const char *> corrected_elsewhere[] = {
        {"zhidoale", "知道了"},       {"shuijaio", "睡觉"},   {"mingitan", "明天"},    {"wozaigsjia", "我在公司家"},
        {"shehuiizhixu", "社会秩序"}, {"jiiaocheng", "教程"}, {"qiianxing", "欺骗性"}, {"dangianpai", "挡箭牌"},
    };
    for (const auto &[keys, expected] : corrected_elsewhere) {
        CHECK(typed(s, keys) == expected);
        CHECK(typed_near(s, keys, {}) == expected);
    }

    const std::pair<int, int> other_layouts[] = {{1, 0}, {2, 1}, {2, 2}};
    for (const auto &[scheme, grid] : other_layouts) {
        msime_set_scheme(s, scheme);
        msime_set_grid(s, grid);
        if (grid != 2) CHECK(listed(s, "cesjiyixia", 'h') == listed(s, "cesjiyixia", 0));
        CHECK(listed(s, "cesjiyixia", 0).find("测试一下") == std::string::npos);
    }
    msime_set_scheme(s, 0);

    CHECK(typed(s, "cesjiyixia") == "测试一下");
    CHECK(std::string(msime_preedit(s)) == "ce shi yi xia");
    CHECK(std::string(msime_raw(s)) == "cesjiyixia");

    CHECK(msime_user_add_word(s, "zhang'wen'qian", "张雯倩") == 1);
    CHECK(typed(s, "zhanfwenqian") == "张雯倩");

    CHECK(typed(s, "cesjiyixia") == "测试一下");
    const int as_typed = first_as_typed(s);
    CHECK(as_typed > 0);
    msime_select(s, as_typed);
    CHECK(typed(s, "cesjiyixia") != "测试一下");

    CHECK(typed(s, "mingtiabzaoshang") == "明天早上");
    CHECK(std::string(msime_commit_raw(s)) == "mingtiabzaoshang");
    CHECK(typed(s, "mingtiabzaoshang") != "明天早上");

    CHECK(typed_near(s, "xesjiyixia", {{0, 'c'}, {3, 'h'}}) == "测试一下");
    typed(s, "xianzai");
    CHECK(typed_near(s, "xesjiyixia", {{0, 'c'}, {3, 'h'}}) == "测试一下");

    CHECK(msime_set_option_by_key(s, "quanpin.autocorrect_deletion", 0) == 1);
    CHECK(msime_set_option_by_key(s, "quanpin.autocorrect_insertion", 0) == 1);
    MsimeLanguageModel *bundled = msime_language_model_open((fixture.dict_dir + "/../model/sc.lm").c_str());
    CHECK(bundled);
    msime_set_language_model(s, bundled);
    for (const char *edited : {"mingttianzaoshang", "mingtianzzaoshang"}) {
        CHECK(typed(s, edited) == "明天早上");
        CHECK(std::string(msime_preedit(s)) == "ming tian zao shang");
        CHECK(std::string(msime_raw(s)) == edited);
    }
    msime_set_language_model(s, nullptr);
    CHECK(typed(s, "mingitanzaoshang") == "明天早上");
    CHECK(typed(s, "mingtianzaoshang") == "明天早上");
    correct_with(s, 0);
    CHECK(typed(s, "mingttianzaoshang") != "明天早上");
    correct_with(s, 1);

    correct_with(s, 0);
    const std::string uncorrected = typed(s, "cesjiyixia");
    CHECK(uncorrected != "测试一下");
    CHECK(typed(s, "cesjiyixia", 3, 'h', 100) == uncorrected);
    return report();
}
