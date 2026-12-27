#include "../support.h"
#include "msime/resources/dictionary.h"
#include "msime/resources/t9_index.h"

#include <string>
#include <vector>

using msime::Dictionary;
using msime::WordItem;

namespace {

const std::string kFixture = std::string(MSIME_FIXTURE_DIR) + "/fixture.msd";
using Texts = std::vector<std::string>;

Texts texts(const std::vector<const WordItem *> &words) {
    Texts out;
    for (const auto *word : words) out.push_back(word->value);
    return out;
}

void lookups(const Dictionary &d) {
    CHECK(d.loaded() && d.size() == 1510);
    CHECK(texts(d.lookup("ni")) == (Texts{"你", "尼"}));
    CHECK(d.lookup("the").front()->weight == 2147483647);
    CHECK(d.lookup_text("你好").front().key == "ni'hao");
    CHECK(d.lookup_text("无此词").empty());
    std::vector<const WordItem *> hao;
    for (const auto *word : d.lookup_jp("nh")) {
        if (word->key == "ni'hao") hao.push_back(word);
    }
    CHECK(texts(hao) == (Texts{"你好", "拟好"}));
    CHECK(hao.front()->key == "ni'hao" && hao.front()->jp == "nh");
    CHECK(texts(d.lookup_prefix("ni")) == (Texts{"你好", "拟好"}));
    CHECK(d.lookup_prefix("").empty());
    CHECK(texts(d.lookup_raw_prefix("ni", 3)) == (Texts{"你", "尼", "你好"}));
    CHECK(d.lookup_raw_prefix("").empty());
    CHECK(d.has_prefix("ni'h") && !d.has_prefix("nj"));
    CHECK(d.syllable_weight("ni") == 1800);
    CHECK(d.syllable_weight("ni") == 1800);
    CHECK(d.syllable_weight("nope") == 0);
}

void only_weighed_single_syllables_are_kept() {
    Dictionary d;
    CHECK(d.load(kFixture));
    CHECK(d.syllable_weight("ni'hao") == 0);
    CHECK(d.syllable_weight("nope") == 0);
    CHECK(d.kept_syllable_weights() == 0);
    CHECK(d.syllable_weight("ni") == 1800);
    CHECK(d.syllable_weight("ni") == 1800);
    CHECK(d.kept_syllable_weights() == 1);
}

Texts nine_keys(const Dictionary &d, const std::string &digits, size_t limit) {
    msime::T9Index index;
    msime::GridInput input;
    input.codes = digits;
    input.precise.assign(digits.size(), 0);
    return texts(index.matches(d, msime::KeyGrid::NineKey, input, limit));
}

void nine_key_english(const Dictionary &d) {
    CHECK(nine_keys(d, "64", 6) == (Texts{"你", "尼"}));
    CHECK(nine_keys(d, "64", 1) == (Texts{"你"}));
    CHECK(nine_keys(d, "8", 6) == (Texts{"the"}));
    CHECK(nine_keys(d, "843", 6) == (Texts{"the"}));
    CHECK(nine_keys(d, "62", 6) == (Texts{"马", "妈"}));
    CHECK(nine_keys(d, "8432", 6).empty());
    CHECK(nine_keys(d, "", 6).empty());
    CHECK(nine_keys(d, "1", 6).empty());
}

void trimming_a_small_cache_keeps_the_revision(const Dictionary &d) {
    const uint64_t revision = d.revision();
    d.trim();
    CHECK(d.revision() == revision);
    CHECK(texts(d.lookup("ni")) == (Texts{"你", "尼"}));
}

void every_word_under_a_prefix_is_listed(const Dictionary &d) {
    CHECK(d.words_with_prefix("").size() == d.size());
    Texts hao;
    for (const auto &word : d.words_with_prefix("ni'h")) {
        CHECK(word.key == "ni'hao");
        hao.push_back(word.value);
    }
    CHECK(hao == (Texts{"你好", "拟好"}));
    CHECK(d.words_with_prefix("nj").empty());
    CHECK(Dictionary().words_with_prefix("").empty());
}

} // namespace

int main() {
    Dictionary d;
    CHECK(!d.loaded());
    CHECK(d.lookup("ni").empty());
    CHECK(d.load(kFixture));
    lookups(d);
    nine_key_english(d);
    trimming_a_small_cache_keeps_the_revision(d);
    every_word_under_a_prefix_is_listed(d);
    only_weighed_single_syllables_are_kept();
    CHECK(!d.load("no/such/file.msd"));
    CHECK(!d.loaded() && d.lookup("ni").empty() && d.syllable_weight("ni") == 0);
    CHECK(d.load(kFixture));
    CHECK(d.syllable_weight("ni") == 1800);
    return report();
}
