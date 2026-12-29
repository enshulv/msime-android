#include "support.h"

#include "msime/capi/correction.h"
#include "msime/lookup/lattice.h"
#include "msime/resources/dictionary.h"
#include "msime/shuangpin/tables.h"
#include "msime/syllables.h"
#include "msime/utf8.h"

#include <algorithm>
#include <string>
#include <vector>

namespace {

const char *const kSyllables[] = {"wo",  "men",  "ming", "tian", "yi",   "qi",  "qu",  "chi", "fan",  "ba",
                                  "jin", "tian", "tian", "qi",   "hen",  "hao", "wo",  "men", "yi",   "qi",
                                  "chu", "qu",   "wan",  "ba",   "zhe",  "ge",  "shi", "hou", "ying", "gai",
                                  "hui", "you",  "wen",  "ti",   "xian", "zai", "kai", "shi", "ce",   "shi"};

std::string top(MsimeSession *s) {
    return msime_candidate_count(s) > 0 ? msime_candidate_text(s, 0) : "";
}

bool all_han(const std::string &text) {
    const std::u32string chars = msime::utf8_to_utf32(text);
    for (const char32_t ch : chars) {
        if (!msime::is_han(ch)) return false;
    }
    return !chars.empty();
}

bool covers_everything_in_han(MsimeSession *s) {
    return all_han(top(s)) && msime_candidate_consumed(s, 0) == static_cast<int>(std::string(msime_raw(s)).size());
}

void type_checking_every_key(MsimeSession *s, const std::string &keys) {
    for (const char ch : keys) {
        msime_input_letter(s, ch);
        const bool held = covers_everything_in_han(s);
        if (!held) std::printf("lost at %s -> %s\n", msime_raw(s), top(s).c_str());
        CHECK(held);
        if (!held) return;
    }
}

void type_digits_checking_every_key(MsimeSession *s, const std::string &digits) {
    for (const char ch : digits) {
        msime_input_digit(s, ch);
        const bool held = covers_everything_in_han(s);
        if (!held) std::printf("lost at %s -> %s\n", msime_raw(s), top(s).c_str());
        CHECK(held);
        if (!held) return;
    }
}

std::string nine_keys(const std::string &letters) {
    std::string out;
    for (const char ch : letters) out.push_back("22233344455566677778889999"[ch - 'a']);
    return out;
}

int index_of(MsimeSession *s, const std::string &text) {
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (text == msime_candidate_text(s, i)) return i;
    }
    return -1;
}

void expect_complete_user_keys(MsimeSession *s) {
    for (int i = 0; i < msime_user_word_count(s); ++i) {
        const std::string key = msime_user_word_key(s, i);
        const bool complete = msime::has_only_complete_syllables(msime::split_key(key));
        if (!complete) std::printf("partial reading stored: %s %s\n", key.c_str(), msime_user_word_text(s, i));
        CHECK(complete);
    }
}

class CountingDictionary : public msime::Dictionary {
  public:
    mutable size_t lookups = 0;

    const std::vector<const msime::WordItem *> &lookup(const std::string &key) const override {
        ++lookups;
        return Dictionary::lookup(key);
    }
    const std::vector<const msime::WordItem *> &lookup_jp(const std::string &jp) const override {
        ++lookups;
        return Dictionary::lookup_jp(jp);
    }
    const std::vector<const msime::WordItem *> &heaviest_jp(const std::string &jp) const override {
        ++lookups;
        return Dictionary::heaviest_jp(jp);
    }
};

size_t lookups_for(CountingDictionary &dictionary, const std::string &input) {
    dictionary.lookups = 0;
    msime::decode_quanpin(input, dictionary, msime::DecodeOptions{});
    return dictionary.lookups;
}

} // namespace

int main(int argc, char **argv) {
    {
        Fixture fixture(argc, argv, "unfinished_input");
        MsimeSession *s = fixture.s;
        for (const char *kind : {"quanpin.autocorrect_transposition", "quanpin.autocorrect_neighbor"}) {
            CHECK(msime_set_option_by_key(s, kind, 0) == 1);
        }

        std::string long_input;
        for (const char *syllable : kSyllables) long_input += syllable;
        type_checking_every_key(s, long_input);

        for (const char *keys : {"wmmtyqqcf", "womenmtyiqiqcf", "womenmigntianyiqiqu", "womenmingtianyiqiquchifanbz"}) {
            msime_clear(s);
            type_checking_every_key(s, keys);
        }

        msime_clear(s);
        type_letters(s, "zhegeshihouyinggaihuiyouwentiv");
        CHECK(top(s) == "这个时候应该会有问题v");

        msime_clear(s);
        type_letters(s, "womenmingtianyiqiq");
        CHECK(std::string(msime_preedit(s)) == "wo men ming tian yi qi q");
        CHECK(index_of(s, "我") >= 0);
        const int we = index_of(s, "我们");
        CHECK(we >= 0);
        if (we >= 0) {
            CHECK(std::string(msime_select(s, we)) == "我们" || msime_composing(s) == 1);
            CHECK(std::string(msime_raw(s)) == "mingtianyiqiq");
            CHECK(covers_everything_in_han(s));
        }

        msime_clear(s);
        type_letters(s, "womenmigntian");
        CHECK(std::string(msime_preedit(s)) == "wo men mi g n tian");

        msime_clear(s);
        CHECK(msime_set_option_by_key(s, "quanpin.autocorrect_insertion", 0) == 1);
        type_letters(s, "nihaoi");
        CHECK(std::string(msime_preedit(s)) == "ni hao i");
        CHECK(msime_set_option_by_key(s, "quanpin.autocorrect_insertion", 1) == 1);

        msime_clear(s);
        type_letters(s, "womenmingtianyiqiq");
        const std::string sentence = msime_select(s, 0);
        CHECK(all_han(sentence));
        CHECK(msime_composing(s) == 0);
        type_letters(s, "womeng");
        msime_select(s, 0);
        expect_complete_user_keys(s);

        msime_clear(s);
        type_letters(s, "fangan");
        for (int round = 0; round < 6 && top(s) != "反感"; ++round) {
            const int at = index_of(s, "反感");
            CHECK(at >= 0);
            if (at < 0) break;
            msime_select(s, at);
            type_letters(s, "fangan");
        }
        CHECK(top(s) == "反感");
        CHECK(std::string(msime_preedit(s)) == "fan gan");

        for (const char *word : {"hello", "github"}) {
            msime_clear(s);
            type_letters(s, word);
            CHECK(top(s) == word);
        }

        msime_clear(s);
        msime_set_scheme(s, 1);
        const auto &profile = msime::shuangpin_profile(static_cast<msime::ShuangpinScheme>(0));
        std::string pairs;
        for (const char *syllable : kSyllables) pairs += msime::shuangpin_encode_syllable(profile, syllable);
        type_checking_every_key(s, pairs);

        msime_clear(s);
        msime_set_scheme(s, 2);
        for (const char *keys : {"womenmingtianyiqiquchifanba", "wmmtyqqcf", "womenmigntian"}) {
            msime_clear(s);
            type_digits_checking_every_key(s, nine_keys(keys));
        }
        msime_clear(s);
        for (const char ch : nine_keys("womenmingtianyiqiquchifanba")) msime_input_digit(s, ch);
        CHECK(top(s) == "我们明天一起去吃饭吧");

        msime_clear(s);
        for (const char ch : nine_keys("womenmingti")) msime_input_digit(s, ch);
        CHECK(top(s) == "我们明天");

        msime_clear(s);
        for (const char ch : nine_keys("wmmtyqqcf")) msime_input_digit(s, ch);
        std::string read = msime_preedit(s);
        CHECK(std::count(read.begin(), read.end(), '\'') + 1 == static_cast<long>(msime::utf8_char_count(top(s))));
    }

    {
        const std::string dict_dir = argc > 1 ? argv[1] : "../../app/src/main/assets/dict";
        CountingDictionary dictionary;
        CHECK(dictionary.load(dict_dir + "/pinyin.msd"));
        std::string initials, typo;
        for (int i = 0; i < 80; ++i) initials.push_back("wmmtyqqcf"[i % 9]);
        while (typo.size() < 80) typo += "womenmign";
        typo.resize(80);
        for (const std::string &input : {initials, typo}) {
            const size_t shorter = lookups_for(dictionary, input.substr(0, 20));
            const size_t longer = lookups_for(dictionary, input);
            std::printf("lookups %zu at 20 keys, %zu at 80\n", shorter, longer);
            CHECK(longer <= shorter * 6);
            CHECK(longer <= input.size() * 24);
        }
    }
    return report();
}
