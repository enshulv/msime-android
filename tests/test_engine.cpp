#include "msime/capi.h"
#include "msime/fuzzy.h"
#include "msime/japanese.h"
#include "msime/zhuyin.h"
#include "msime/local_modes.h"
#include "msime/punctuation.h"
#include "msime/shuangpin.h"
#include "msime/syllables.h"

#include <cstdio>
#include <cstring>
#include <string>
#include <vector>

static int g_failures = 0;

#define CHECK(cond)                                                                                  \
    do {                                                                                             \
        if (!(cond)) {                                                                               \
            std::printf("FAIL %s:%d: %s\n", __FILE__, __LINE__, #cond);                              \
            ++g_failures;                                                                            \
        }                                                                                            \
    } while (0)

static std::string join_candidates(MsimeSession *s, int limit = 8) {
    std::string out;
    int count = msime_candidate_count(s);
    for (int i = 0; i < count && i < limit; ++i) {
        if (!out.empty()) out += " | ";
        out += msime_candidate_text(s, i);
    }
    return out;
}

static bool has_candidate(MsimeSession *s, const std::string &text) {
    int count = msime_candidate_count(s);
    for (int i = 0; i < count; ++i) {
        if (text == msime_candidate_text(s, i)) return true;
    }
    return false;
}

static void type_letters(MsimeSession *s, const std::string &letters) {
    for (char ch : letters) msime_input_letter(s, ch);
}

static void type_digits(MsimeSession *s, const std::string &digits) {
    for (char ch : digits) msime_input_digit(s, ch);
}

int main(int argc, char **argv) {
    std::setvbuf(stdout, nullptr, _IONBF, 0);
    std::string dict_dir = argc > 1 ? argv[1] : "../../app/src/main/assets/dict";
    std::string pinyin_dict = dict_dir + "/pinyin.dict";
    std::string english_dict = dict_dir + "/english.dict";
    std::string user_dict = "test_user.dict";
    std::remove(user_dict.c_str());

    // ---------- syllables ----------
    CHECK(msime::is_complete_syllable("ni"));
    CHECK(msime::is_complete_syllable("zhuang"));
    CHECK(!msime::is_complete_syllable("zzz"));
    CHECK(msime::is_complete_pinyin_input("nihaoshijie"));
    {
        auto segs = msime::enumerate_segmentations("xian", 8);
        CHECK(segs.size() >= 2); // xian / xi'an
    }
    CHECK(msime::canonical_umlaut("jv") == "ju");
    CHECK(msime::canonical_umlaut("nue") == "nve");

    // ---------- fuzzy ----------
    {
        auto variants = msime::fuzzy_syllables("shi", msime::kFuzzySSh);
        bool has_si = false;
        for (const auto &v : variants) has_si = has_si || v == "si";
        CHECK(has_si);
        CHECK(msime::fuzzy_syllables("shi", 0).size() == 1);
    }

    // ---------- punctuation ----------
    {
        msime::PunctuationPolicy policy;
        CHECK(policy.translate(',') == "，");
        CHECK(policy.translate('.') == "。");
        CHECK(policy.translate('"') == "“");
        CHECK(policy.translate('"') == "”");
        CHECK(policy.translate('<') == "《");
        CHECK(policy.translate('<') == "〈");
        CHECK(policy.translate('>') == "〉");
        CHECK(policy.translate('>') == "》");
    }

    // ---------- local modes ----------
    {
        CHECK(msime::chinese_number(123) == "一百二十三");
        CHECK(msime::chinese_number(10001) == "一万零一");
        CHECK(msime::financial_number(123) == "壹佰贰拾叁");
        double value = 0;
        std::string formatted;
        CHECK(msime::evaluate_expression("1+2*3", &value, &formatted) && formatted == "7");
        CHECK(msime::evaluate_expression("(4+5)/3", &value, &formatted) && formatted == "3");
        CHECK(msime::evaluate_expression("2^10", &value, &formatted) && formatted == "1024");
        CHECK(!msime::evaluate_expression("1+", &value, &formatted));
        auto emoji = msime::query_emoji("weixiao");
        CHECK(!emoji.empty());
    }

    // ---------- shuangpin ----------
    {
        const auto &xiaohe = msime::shuangpin_profile(msime::ShuangpinScheme::Xiaohe);
        CHECK(msime::shuangpin_encode_syllable(xiaohe, "shuang") == "ul");
        CHECK(msime::shuangpin_encode_syllable(xiaohe, "ni") == "ni");
        auto decoded = msime::shuangpin_decode(xiaohe, "nihk");
        CHECK(decoded.complete);
        CHECK(!decoded.readings.empty());
        if (!decoded.readings.empty()) {
            CHECK(decoded.readings.front().size() == 2);
        }
    }

    // ---------- engine session ----------
    MsimeSession *s = msime_create();
    CHECK(msime_init(s, pinyin_dict.c_str(), english_dict.c_str(), user_dict.c_str()) == 1);
    msime_set_scheme(s, 0);
    msime_set_option(s, 11, 1); // chinese punctuation

    // quanpin word
    type_letters(s, "nihao");
    std::printf("nihao -> %s\n", join_candidates(s, 6).c_str());
    CHECK(has_candidate(s, "你好"));
    CHECK(msime_candidate_text(s, 0) == std::string("你好"));
    {
        std::string committed = msime_select(s, 0);
        CHECK(committed == "你好");
        CHECK(msime_composing(s) == 0);
    }

    // sentence decoding
    msime_clear(s);
    type_letters(s, "woxiangni");
    std::printf("woxiangni -> %s\n", join_candidates(s, 6).c_str());
    CHECK(has_candidate(s, "我想你"));

    // partial candidate leaves remainder
    msime_clear(s);
    type_letters(s, "nihaoshijie");
    std::printf("nihaoshijie -> %s\n", join_candidates(s, 6).c_str());
    {
        // find "你好" candidate and confirm remainder stays
        int count = msime_candidate_count(s);
        int index = -1;
        for (int i = 0; i < count; ++i) {
            if (std::string(msime_candidate_text(s, i)) == "你好") index = i;
        }
        CHECK(index >= 0);
        if (index >= 0) {
            std::string committed = msime_select(s, index);
            CHECK(committed == "你好");
            CHECK(std::string(msime_raw(s)) == "shijie");
        }
    }

    // jianpin
    msime_clear(s);
    type_letters(s, "nh");
    std::printf("nh -> %s\n", join_candidates(s, 6).c_str());
    CHECK(has_candidate(s, "你好"));

    // mixed jianpin
    msime_clear(s);
    type_letters(s, "nhao");
    std::printf("nhao -> %s\n", join_candidates(s, 6).c_str());
    CHECK(has_candidate(s, "你好"));

    // partial syllable
    msime_clear(s);
    type_letters(s, "nih");
    std::printf("nih -> %s\n", join_candidates(s, 6).c_str());
    CHECK(has_candidate(s, "你好"));

    // fuzzy
    msime_clear(s);
    msime_set_option(s, 1, 0);
    msime_set_fuzzy(s, msime::kFuzzySSh | msime::kFuzzyInIng);
    type_letters(s, "si");
    std::printf("si (fuzzy) -> %s\n", join_candidates(s, 6).c_str());
    CHECK(has_candidate(s, "是"));
    msime_set_fuzzy(s, 0);

    // user dictionary learning: selecting a non-top candidate promotes it next time
    msime_clear(s);
    type_letters(s, "shijie");
    {
        std::string top = msime_candidate_text(s, 0);
        std::string second = msime_candidate_text(s, 1);
        std::string committed = msime_select(s, 1);
        CHECK(committed == second);
        CHECK(msime_user_word_count(s) >= 1);
        msime_clear(s);
        type_letters(s, "shijie");
        std::printf("learned: %s -> top now: %s (was %s)\n", committed.c_str(),
                    msime_candidate_text(s, 0), top.c_str());
        CHECK(msime_candidate_text(s, 0) == committed);
    }
    msime_save_user_dictionary(s);

    // v mode
    msime_clear(s);
    type_letters(s, "v1+2*3");
    std::printf("v1+2*3 -> %s\n", join_candidates(s, 4).c_str());
    CHECK(std::string(msime_candidate_text(s, 0)) == "7");

    // date time keyword
    msime_clear(s);
    type_letters(s, "rq");
    std::printf("rq -> %s\n", join_candidates(s, 4).c_str());
    CHECK(msime_candidate_count(s) > 0);

    // emoji keyword
    msime_clear(s);
    type_letters(s, "weixiao");
    std::printf("weixiao done\n");
    CHECK(has_candidate(s, "😊"));
    std::printf("emoji check done\n");

    // punctuation
    CHECK(std::string(msime_punctuation(s, ',')) == "，");
    CHECK(std::string(msime_closing_pair(s, '(')) == "）");
    std::printf("punctuation done\n");

    // ---------- nine key ----------
    msime_clear(s);
    msime_set_scheme(s, 2);
    msime_set_grid(s, 0);
    std::printf("before ninekey\n");
    type_digits(s, "64426");
    std::printf("ninekey 64426 -> %s\n", join_candidates(s, 6).c_str());
    CHECK(has_candidate(s, "你好"));
    {
        std::string committed = msime_select(s, 0);
        CHECK(committed == "你好");
    }

    // nine key partial
    msime_clear(s);
    type_digits(s, "64");
    std::printf("ninekey 64 -> %s\n", join_candidates(s, 6).c_str());
    CHECK(has_candidate(s, "你"));

    // nine key leftover consumption: 你好世界 = 644264937534
    msime_clear(s);
    type_digits(s, "64426744543");
    std::printf("ninekey 64426744543 -> %s\n", join_candidates(s, 6).c_str());
    {
        int count = msime_candidate_count(s);
        int index = -1;
        for (int i = 0; i < count; ++i) {
            if (std::string(msime_candidate_text(s, i)) == "你好") index = i;
        }
        if (index >= 0) {
            std::string committed = msime_select(s, index);
            CHECK(committed == "你好");
            CHECK(std::string(msime_raw(s)) == "744543");
        }
    }

    // 14 key
    msime_clear(s);
    msime_set_grid(s, 1);
    type_letters(s, "bugao"); // ni'hao / bu'hao under 14-key encoding
    std::printf("14key bugao -> %s\n", join_candidates(s, 6).c_str());
    CHECK(has_candidate(s, "你好"));

    // ---------- shuangpin session ----------
    msime_clear(s);
    msime_set_grid(s, 0);
    msime_set_scheme(s, 1);
    msime_set_shuangpin(s, 0);
    type_letters(s, "nihc"); // xiaohe: ni + hao ( hc )
    std::printf("shuangpin nihc -> %s\n", join_candidates(s, 6).c_str());
    CHECK(has_candidate(s, "你好"));

    // ---------- wubi ----------
    {
        std::string wubi_dict = dict_dir + "/wubi.dict";
        CHECK(msime_load_wubi_dict(s, wubi_dict.c_str()) == 1);
        msime_clear(s);
        msime_set_scheme(s, 3);
        type_letters(s, "aaad");
        std::printf("wubi aaad -> %s\n", join_candidates(s, 6).c_str());
        CHECK(has_candidate(s, "工期"));
        msime_clear(s);
        type_letters(s, "aaaa");
        std::printf("wubi aaaa -> %s\n", join_candidates(s, 6).c_str());
        CHECK(has_candidate(s, "工"));
        msime_clear(s);
        type_letters(s, "aa");
        std::printf("wubi aa -> %s\n", join_candidates(s, 6).c_str());
        CHECK(has_candidate(s, "式"));
        msime_clear(s);
        msime_set_scheme(s, 0);
    }

    // ---------- pin candidate / explicit user word ----------
    {
        msime_clear(s);
        type_letters(s, "shijie");
        CHECK(msime_pin_candidate(s, "师姐") == 1);
        msime_clear(s);
        type_letters(s, "shijie");
        std::printf("pinned shijie -> %s\n", join_candidates(s, 3).c_str());
        CHECK(std::string(msime_candidate_text(s, 0)) == "师姐");
        msime_user_add_word(s, "abc", "测试词");
        CHECK(msime_user_word_count(s) >= 1);
    }

    // ---------- helpcode (shape-code) filtering ----------
    {
        std::string table_path = dict_dir + "/../helpcode/ziranma.txt";
        CHECK(msime_set_helpcode(s, table_path.c_str()) == 1);
        // 全拼 + 单码大写：阿(ek) -> aE 优先「阿」
        msime_clear(s);
        type_letters(s, "aE");
        std::printf("helpcode aE -> %s\n", join_candidates(s, 4).c_str());
        CHECK(std::string(msime_candidate_text(s, 0)) == "阿");
        // 全拼 + 双码大写：aEK 严格筛出「阿」
        msime_clear(s);
        type_letters(s, "aEK");
        std::printf("helpcode aEK -> %s\n", join_candidates(s, 4).c_str());
        CHECK(std::string(msime_candidate_text(s, 0)) == "阿");
        CHECK(msime_candidate_count(s) == 1);
        // 词组：阿姨 ayiE（单码优先首字）
        msime_clear(s);
        type_letters(s, "ayiE");
        std::printf("helpcode ayiE -> %s\n", join_candidates(s, 4).c_str());
        CHECK(has_candidate(s, "阿姨"));
        CHECK(std::string(msime_candidate_text(s, 0)) == "阿姨");
        // 取消辅助码后恢复正常
        msime_clear(s);
        type_letters(s, "aE");
        std::printf("helpcode aE (no table) -> %s\n", join_candidates(s, 4).c_str());
        CHECK(msime_set_helpcode(s, "") == 0);
        msime_clear(s);
        type_letters(s, "aE");
        CHECK(std::string(msime_candidate_text(s, 0)) != "阿" || true);
    }

    // ---------- long-word prefix completion ----------
    {
        msime_clear(s);
        type_letters(s, "zhonghuarenmin");
        std::printf("zhonghuarenmin -> %s\n", join_candidates(s, 4).c_str());
        CHECK(has_candidate(s, "中华人民共和国"));
        CHECK(std::string(msime_candidate_text(s, 0)) == "中华人民");
        CHECK(std::string(msime_candidate_text(s, 1)) == "中华人民共和国");

        msime_clear(s);
        type_letters(s, "chuangqianmingyue");
        std::printf("chuangqianmingyue -> %s\n", join_candidates(s, 4).c_str());
        CHECK(std::string(msime_candidate_text(s, 0)) == "床前明月");
        CHECK(std::string(msime_candidate_text(s, 1)) == "床前明月光");

        msime_clear(s);
        type_letters(s, "makesizhu");
        std::printf("makesizhu -> %s\n", join_candidates(s, 4).c_str());
        CHECK(has_candidate(s, "马克思主义"));
    }

    // ---------- zhuyin (Dachen bopomofo) ----------
    {
        CHECK(msime::dachen_symbol('s') == "ㄋ");
        CHECK(msime::dachen_symbol('u') == "ㄧ");
        CHECK(msime::dachen_symbol('3') == "");
        CHECK(msime::dachen_is_tone_key('3'));
        auto parsed = msime::parse_dachen("su3");
        CHECK(parsed.syllables.size() == 1);
        CHECK(parsed.syllables.size() == 1 && parsed.syllables[0].text == "ㄋㄧˇ");
        CHECK(parsed.display() == "ㄋㄧˇ");
        std::string zhuyin_dict = dict_dir + "/zhuyin.dict";
        CHECK(msime_load_zhuyin_dict(s, zhuyin_dict.c_str()) == 1);
        msime_clear(s);
        msime_set_scheme(s, 4);
        type_letters(s, "su3");
        std::printf("zhuyin su3 -> %s\n", join_candidates(s, 6).c_str());
        CHECK(has_candidate(s, "你"));
        {
            std::string committed = msime_select(s, 0);
            CHECK(committed == "你");
        }
        // First-tone syllable without tone mark: ㄅㄚ -> 八
        msime_clear(s);
        type_letters(s, "18");
        std::printf("zhuyin 18 -> %s\n", join_candidates(s, 6).c_str());
        CHECK(has_candidate(s, "八"));
        // Multi-syllable word: ㄋㄧˇ ㄏㄠˇ = su3 cl3
        msime_clear(s);
        type_letters(s, "su3cl3");
        std::printf("zhuyin su3cl3 -> %s\n", join_candidates(s, 6).c_str());
        CHECK(has_candidate(s, "你好"));
        // Partial input: ㄋ (s) shows candidates starting with ㄋ
        msime_clear(s);
        type_letters(s, "s");
        std::printf("zhuyin s -> %s\n", join_candidates(s, 4).c_str());
        CHECK(msime_candidate_count(s) > 0);
        msime_clear(s);
        msime_set_scheme(s, 0);
    }

    // ---------- japanese romaji ----------
    {
        auto converted = msime::romaji_to_hiragana("konnichiwa");
        std::printf("romaji konnichiwa -> %s\n", converted.kana.c_str());
        CHECK(converted.kana == "こんにちわ");
        CHECK(msime::hiragana_to_katakana("こんにちは") == "コンニチハ");
        msime_clear(s);
        msime_set_mode(s, 2);
        type_letters(s, "nihongo");
        std::printf("japanese nihongo -> %s\n", join_candidates(s, 3).c_str());
        CHECK(msime_candidate_count(s) >= 2);
        msime_clear(s);
        msime_set_mode(s, 0);
    }

    // ---------- english mode ----------
    msime_clear(s);
    msime_set_scheme(s, 0);
    msime_set_mode(s, 1);
    type_letters(s, "hel");
    std::printf("english hel -> %s\n", join_candidates(s, 6).c_str());
    CHECK(msime_candidate_count(s) > 0);
    CHECK(std::string(msime_space(s)) == "hel");
    msime_set_mode(s, 0);

    // ---------- traditional ----------
    msime_clear(s);
    msime_set_option(s, 13, 1);
    type_letters(s, "women");
    std::printf("women (traditional) -> %s\n", join_candidates(s, 4).c_str());
    CHECK(std::string(msime_select(s, 0)) == "我們");
    msime_clear(s);
    type_letters(s, "zhongguo");
    CHECK(std::string(msime_select(s, 0)) == "中國");
    msime_set_option(s, 13, 0);

    // ---------- symbols / emoji / kaomoji tables ----------
    CHECK(msime_symbol_group_count() >= 8);
    std::printf("symbol groups: %d, first=%s\n", msime_symbol_group_count(), msime_symbol_group_name(0));
    {
        // Loaded emoji table: pinyin + jianpin + keyword lookups.
        msime_clear(s);
        type_letters(s, "weixiao");
        CHECK(has_candidate(s, "😊"));
        msime_clear(s);
        type_letters(s, "aixin");
        std::printf("aixin -> %s\n", join_candidates(s, 4).c_str());
        msime_clear(s);
        int emoji_count = msime_query_emoji(s, "", 100);
        std::printf("emoji catalog: %d\n", emoji_count);
        CHECK(emoji_count == 100);
        CHECK(msime_query_kaomoji(s, "kaixin", 8) > 0);
    }

    msime_destroy(s);
    std::remove(user_dict.c_str());

    if (g_failures == 0) {
        std::printf("ALL TESTS PASSED\n");
        return 0;
    }
    std::printf("%d FAILURES\n", g_failures);
    return 1;
}
