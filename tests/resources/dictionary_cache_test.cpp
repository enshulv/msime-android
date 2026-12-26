#include "../support.h"
#include "msime/learning/user_dictionary.h"
#include "msime/resources/dictionary.h"
#include "msime/resources/grid.h"
#include "msime/resources/t9_index.h"
#include "msime/session.h"

#include <algorithm>
#include <random>
#include <string>
#include <vector>

using msime::Dictionary;
using msime::WordItem;

namespace {

constexpr size_t kOneQueryAdds = 30000;

using Words = std::vector<std::string>;

Words spelled(const std::vector<const WordItem *> &items) {
    Words out;
    for (const auto *item : items) out.push_back(item->key + '=' + item->value + ':' + std::to_string(item->weight));
    return out;
}

std::string random_letters(std::mt19937 &random, size_t longest) {
    std::string out;
    for (size_t length = 1 + random() % longest; out.size() < length;) out.push_back(char('a' + random() % 26));
    return out;
}

void misses_stay_bounded(const Dictionary &dictionary) {
    std::mt19937 random(3);
    size_t most = 0;
    for (int round = 0; round < 10000; ++round) {
        std::string key = "vv";
        while (key.size() < 12) key.push_back(char('a' + random() % 26));
        dictionary.trim();
        CHECK(dictionary.lookup(key).empty());
        CHECK(dictionary.lookup_jp(key).empty());
        CHECK(dictionary.lookup_raw_prefix(key, 24).empty());
        CHECK(dictionary.lookup_letters(key, 6).empty());
        most = std::max(most, dictionary.remembered());
    }
    CHECK(most > 0);
    CHECK(most <= Dictionary::kRememberedWords + 4);
}

void loading_again_forgets_the_previous_file(const std::string &dir) {
    Dictionary reused, fresh;
    CHECK(reused.load(dir + "/wubi86.msd"));
    reused.lookup("a");
    reused.lookup_jp("n");
    reused.lookup_raw_prefix("a", 8);
    reused.syllable_weight("a");
    CHECK(reused.load(dir + "/pinyin.msd"));
    CHECK(fresh.load(dir + "/pinyin.msd"));
    CHECK(spelled(reused.lookup("a")) == spelled(fresh.lookup("a")));
    CHECK(spelled(reused.lookup_jp("n")) == spelled(fresh.lookup_jp("n")));
    CHECK(spelled(reused.lookup_raw_prefix("a", 8)) == spelled(fresh.lookup_raw_prefix("a", 8)));
    CHECK(reused.syllable_weight("a") == fresh.syllable_weight("a"));
}

void english_initials_survive_the_cap(const Dictionary &english) {
    const size_t counted = english.remembered();
    const auto first = english.lookup_raw_prefix("s", english.size());
    CHECK(first.size() > 1000);
    CHECK(english.remembered() == counted);
    misses_stay_bounded(english);
    CHECK(english.lookup_raw_prefix("s", english.size()) == first);
}

void looking_up_stays_bounded_and_unchanged(const Dictionary &used, const Dictionary &fresh) {
    std::mt19937 random(1);
    size_t drops = 0;
    for (int round = 0; round < 10000; ++round) {
        const std::string key = random_letters(random, 6);
        const size_t before = used.remembered();
        used.trim();
        if (used.remembered() < before) ++drops;
        CHECK(used.remembered() <= Dictionary::kRememberedWords);
        const auto &exact = used.lookup(key);
        const auto &initials = used.lookup_jp(key.substr(0, 3));
        const auto longer =
            round % 20 == 0 ? used.lookup_raw_prefix(key.substr(0, 2), 24) : std::vector<const WordItem *>{};
        if (round % 100 != 0) continue;
        fresh.trim();
        CHECK(spelled(exact) == spelled(fresh.lookup(key)));
        CHECK(spelled(initials) == spelled(fresh.lookup_jp(key.substr(0, 3))));
        CHECK(spelled(longer) == spelled(fresh.lookup_raw_prefix(key.substr(0, 2), 24)));
    }
    CHECK(drops > 0);
}

void typing_stays_bounded(const Dictionary &pinyin, const Dictionary &english) {
    msime::UserDictionary user;
    msime::Session session;
    session.set_user_dictionary(&user);
    session.set_dictionary(&pinyin);
    session.set_english_dictionary(&english);
    std::mt19937 random(2);
    size_t most = 0;
    for (int key = 0; key < 1500; ++key) {
        if (key % 7 == 0) session.clear_composition();
        session.input_letter(char('a' + random() % 26));
        most = std::max({most, pinyin.remembered(), english.remembered()});
    }
    CHECK(most <= Dictionary::kRememberedWords + kOneQueryAdds);
}

bool heavier(const WordItem *a, const WordItem *b) {
    if (a->weight != b->weight) return a->weight > b->weight;
    if (a->value != b->value) return a->value < b->value;
    return a->key < b->key;
}

// The scan of the format this one replaced: codes in byte order, so many words of each, then the heaviest.
Words expected_under(const Dictionary &dictionary, const std::string &prefix, size_t per_code, size_t last_code_from,
                     size_t limit) {
    std::vector<const WordItem *> hits;
    std::string code;
    size_t of_code = 0;
    for (const auto &item : dictionary.entries()) {
        if (item.key.compare(0, prefix.size(), prefix) != 0) continue;
        if (item.key != code) {
            if (hits.size() >= last_code_from) break;
            code = item.key;
            of_code = 0;
        }
        if (of_code++ < per_code) hits.push_back(&item);
    }
    std::sort(hits.begin(), hits.end(), heavier);
    if (hits.size() > limit) hits.resize(limit);
    return spelled(hits);
}

void prefixes_match_a_plain_scan(const Dictionary &pinyin, const Dictionary &english) {
    constexpr size_t every = static_cast<size_t>(-1);
    for (const char *prefix : {"n", "s", "zh", "ni'h", "xian"}) {
        CHECK(spelled(pinyin.lookup_raw_prefix(prefix, 24)) == expected_under(pinyin, prefix, 3, 4000, 24));
    }
    for (const char *prefix : {"a", "s", "th", "comp"}) {
        CHECK(spelled(english.lookup_raw_prefix(prefix, 8)) == expected_under(english, prefix, every, every, 8));
    }
}

void nine_key_matches_a_plain_scan(const Dictionary &english) {
    const msime::T9Index index;
    for (const std::string digits : {"2", "7", "43", "843", "4663"}) {
        std::vector<int32_t> expected;
        for (const auto &item : english.entries()) {
            if (item.key.size() < digits.size()) continue;
            std::string code;
            for (char letter : item.key) {
                if (letter < 'a' || letter > 'z') break;
                code.push_back(msime::grid_code_of(msime::KeyGrid::NineKey, letter));
            }
            if (code.size() == item.key.size() && code.compare(0, digits.size(), digits) == 0) {
                expected.push_back(item.weight);
            }
        }
        std::sort(expected.begin(), expected.end(), std::greater<int32_t>());
        if (expected.size() > 6) expected.resize(6);
        std::vector<int32_t> found;
        for (const auto *item : index.matches(english, digits, 6)) found.push_back(item->weight);
        CHECK(!expected.empty());
        CHECK(found == expected);
    }
}

} // namespace

int main(int argc, char **argv) {
    CHECK(argc > 1);
    const std::string dir = argv[1];
    Dictionary pinyin, english, fresh;
    CHECK(pinyin.load(dir + "/pinyin.msd"));
    CHECK(fresh.load(dir + "/pinyin.msd"));
    CHECK(english.load(dir + "/english.msd", Dictionary::Contents::English));
    loading_again_forgets_the_previous_file(dir);
    misses_stay_bounded(pinyin);
    looking_up_stays_bounded_and_unchanged(pinyin, fresh);
    english_initials_survive_the_cap(english);
    typing_stays_bounded(pinyin, english);
    prefixes_match_a_plain_scan(pinyin, english);
    nine_key_matches_a_plain_scan(english);
    return report();
}
