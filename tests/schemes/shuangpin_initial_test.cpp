#include "helpcode_support.h"

#include "msime/capi/helpcode.h"
#include "msime/schemes/shuangpin_layout.h"
#include "msime/shuangpin/tables.h"

#include <algorithm>

namespace {

constexpr size_t kCompared = 12;

std::vector<std::string> pinyin_words(MsimeSession *s, const std::string &keys) {
    type_keys(s, keys);
    std::vector<std::string> out = word_candidates(s);
    if (out.size() > kCompared) out.resize(kCompared);
    return out;
}

bool every_candidate_takes_one_key(MsimeSession *s) {
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        if (msime_candidate_consumed(s, i) != 1) return false;
    }
    return true;
}

void an_initial_key_reads_like_its_initial(MsimeSession *s) {
    for (int index = 0; index < msime::shuangpin_scheme_count(); ++index) {
        const auto &profile = msime::shuangpin_profile(static_cast<msime::ShuangpinScheme>(index));
        for (const auto &[initial, key] : profile.initials) {
            if (std::any_of(profile.zero_initials.begin(), profile.zero_initials.end(),
                            [&key = key](const auto &zero) { return zero.second.substr(0, 1) == key; }))
                continue;
            msime_set_scheme(s, 0);
            const std::vector<std::string> expected = pinyin_words(s, initial);
            msime_set_scheme(s, 1);
            msime_set_shuangpin(s, index);
            const std::vector<std::string> typed = pinyin_words(s, key);
            CHECK(!expected.empty());
            CHECK(typed == expected);
            CHECK(every_candidate_takes_one_key(s));
            CHECK(msime_candidate_count(s) > 1);
            CHECK(all_candidates(s).back() == key);
        }
    }
}

void a_key_that_also_opens_zero_initial_syllables_offers_both(MsimeSession *s) {
    msime_set_scheme(s, 1);
    msime_set_shuangpin(s, 2);
    type_keys(s, "e");
    CHECK(before(s, "恩", "是"));
    CHECK(position_of(s, "是") >= 0);
    CHECK(top(s) != "是");
    CHECK(all_candidates(s).back() == "e");
}

void a_custom_layout_follows_its_own_keys(MsimeSession *s) {
    std::string text = msime::shuangpin_layout_text(msime::shuangpin_profile(msime::ShuangpinScheme::Xiaohe));
    text.replace(text.find("sh = \"u\""), 8, "sh = \"v\"");
    text.replace(text.find("zh = \"v\""), 8, "zh = \"u\"");
    CHECK(msime_load_shuangpin_layout(s, "custom/initial", text.c_str()) == 0);
    msime_set_scheme(s, 1);
    msime_set_shuangpin(s, 0);
    CHECK(msime_set_option_text_by_key(s, "android.shuangpin_custom", "custom/initial") == 1);
    type_keys(s, "u");
    CHECK(position_of(s, "这") >= 0);
    CHECK(before(s, "这", "是"));
    CHECK(msime_set_option_text_by_key(s, "android.shuangpin_custom", "") == 1);
}

void a_vowel_that_is_no_initial_is_unchanged(MsimeSession *s) {
    msime_set_scheme(s, 1);
    msime_set_shuangpin(s, 0);
    type_keys(s, "a");
    CHECK(top(s) == "啊");
    CHECK(position_of(s, "a") < 0);
}

void selecting_leaves_nothing_behind(MsimeSession *s) {
    msime_set_scheme(s, 1);
    msime_set_shuangpin(s, 0);
    type_keys(s, "u");
    CHECK(std::string(msime_select(s, position_of(s, "是"))) == "是");
    CHECK(msime_composing(s) == 0);
}

std::vector<std::string> dictionary_words(MsimeSession *s, const std::string &keys) {
    type_keys(s, keys);
    std::vector<std::string> out;
    for (int i = 0; i < msime_candidate_count(s) && out.size() < kCompared; ++i) {
        const std::string source = msime_candidate_source(s, i);
        if (source == "quanpin" || source == "jianpin" || source == "prefix" || source == "sentence")
            out.emplace_back(msime_candidate_text(s, i));
    }
    return out;
}

void a_trailing_initial_key_is_looked_up_by_its_initial(MsimeSession *s) {
    msime_set_scheme(s, 1);
    msime_set_shuangpin(s, 0);
    type_keys(s, "nihcu");
    const int at = position_of(s, "你好是");
    CHECK(at >= 0);
    CHECK(at >= 0 && msime_candidate_consumed(s, at) == 5);
}

void keys_that_spell_no_syllable_read_as_initials(MsimeSession *s) {
    const struct {
        const char *keys, *pinyin;
    } rows[] = {{"bz", "bz"}, {"bzu", "bzsh"}};
    for (const auto &row : rows) {
        msime_set_scheme(s, 0);
        const std::vector<std::string> expected = dictionary_words(s, row.pinyin);
        CHECK(!expected.empty());
        msime_set_scheme(s, 1);
        msime_set_shuangpin(s, 0);
        CHECK(dictionary_words(s, row.keys) == expected);
        CHECK(all_candidates(s).back() == row.keys);
    }
}

void syllables_before_unmatched_initials_still_give_words(MsimeSession *s) {
    msime_set_scheme(s, 1);
    msime_set_shuangpin(s, 0);
    type_keys(s, "nihcbz");
    CHECK(msime_candidate_consumed(s, 0) == 6);
    CHECK(all_candidates(s).back() == "nihcbz");
    CHECK(std::string(msime_select(s, position_of(s, "你好"))).empty());
    CHECK(std::string(msime_picked_text(s)) == "你好");
    CHECK(std::string(msime_raw(s)) == "bz");
}

void keys_that_spell_a_syllable_stay_that_syllable(MsimeSession *s) {
    msime_set_scheme(s, 1);
    msime_set_shuangpin(s, 0);
    type_keys(s, "uv");
    CHECK(top(s) == "谁");
}

bool offers_something_to_commit(MsimeSession *s, const std::string &typed) {
    if (position_of(s, typed) >= 0) return true;
    for (int i = 0; i < msime_candidate_count(s); ++i) {
        const std::string source = msime_candidate_source(s, i);
        if (source != "emoji" && source != "kaomoji" && source != "symbol") return true;
    }
    return false;
}

void no_input_is_left_without_letters_or_words(MsimeSession *s) {
    for (int scheme : {0, 1}) {
        msime_set_scheme(s, scheme);
        msime_set_shuangpin(s, 0);
        for (char first = 'a'; first <= 'z'; ++first) {
            for (char second = 'a' - 1; second <= 'z'; ++second) {
                std::string typed{first};
                if (second >= 'a') typed += second;
                type_keys(s, typed);
                const bool covered = offers_something_to_commit(s, typed);
                if (!covered) std::printf("scheme %d input %s\n", scheme, typed.c_str());
                CHECK(covered);
            }
        }
    }
}

} // namespace

int main(int argc, char **argv) {
    Fixture fixture(argc, argv, "shuangpin_initial");
    MsimeSession *s = fixture.s;
    an_initial_key_reads_like_its_initial(s);
    a_key_that_also_opens_zero_initial_syllables_offers_both(s);
    a_custom_layout_follows_its_own_keys(s);
    a_vowel_that_is_no_initial_is_unchanged(s);
    selecting_leaves_nothing_behind(s);
    a_trailing_initial_key_is_looked_up_by_its_initial(s);
    keys_that_spell_no_syllable_read_as_initials(s);
    syllables_before_unmatched_initials_still_give_words(s);
    keys_that_spell_a_syllable_stay_that_syllable(s);
    no_input_is_left_without_letters_or_words(s);
    return report();
}
