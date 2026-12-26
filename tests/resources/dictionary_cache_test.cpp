#include "../support.h"
#include "msime/resources/dictionary.h"
#include "msime/resources/grid.h"
#include "msime/resources/t9_index.h"
#include "msime/session.h"

#include <algorithm>
#include <cstring>
#include <fstream>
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

long resident_kb() {
    std::ifstream status("/proc/self/status");
    std::string line;
    while (std::getline(status, line)) {
        if (line.rfind("VmRSS:", 0) == 0) return std::stol(line.substr(6));
    }
    return 0;
}

void looking_up_stays_bounded_and_unchanged(const Dictionary &used, const Dictionary &fresh) {
    std::mt19937 random(1);
    const long before_kb = resident_kb();
    size_t most = 0;
    size_t drops = 0;
    for (int round = 0; round < 25000; ++round) {
        const std::string key = random_letters(random, 6);
        const size_t before = used.remembered();
        used.trim();
        if (used.remembered() < before) ++drops;
        most = std::max(most, used.remembered());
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
    std::printf("remembered at most %zu after trim, resident grew %ld kB\n", most, resident_kb() - before_kb);
    CHECK(most <= Dictionary::kRememberedWords);
    CHECK(drops > 0);
}

void misses_stay_bounded(const Dictionary &dictionary) {
    std::mt19937 random(3);
    const long before_kb = resident_kb();
    size_t most = 0;
    for (int round = 0; round < 25000; ++round) {
        std::string key = "vv";
        while (key.size() < 12) key.push_back(char('a' + random() % 26));
        dictionary.trim();
        CHECK(dictionary.lookup(key).empty());
        CHECK(dictionary.lookup_jp(key).empty());
        CHECK(dictionary.lookup_raw_prefix(key, 24).empty());
        CHECK(dictionary.lookup_letters(key, 6).empty());
        most = std::max(most, dictionary.remembered());
    }
    std::printf("misses remembered at most %zu, resident grew %ld kB\n", most, resident_kb() - before_kb);
    CHECK(most <= Dictionary::kRememberedWords + 4);
}

void typing_stays_bounded(const Dictionary &pinyin, const Dictionary &english) {
    msime::Session session;
    session.set_dictionary(&pinyin);
    session.set_english_dictionary(&english);
    std::mt19937 random(2);
    size_t most = 0;
    for (int key = 0; key < 2000; ++key) {
        if (key % 7 == 0) session.clear_composition();
        session.input_letter(char('a' + random() % 26));
        most = std::max({most, pinyin.remembered(), english.remembered()});
    }
    std::printf("typing remembered at most %zu\n", most);
    CHECK(most <= Dictionary::kRememberedWords + kOneQueryAdds);
}

void loading_again_forgets_the_previous_file(const std::string &dir) {
    Dictionary reused, fresh;
    CHECK(reused.load(dir + "/wubi86.msd"));
    reused.lookup("a");
    reused.lookup_jp("n");
    reused.lookup_raw_prefix("a", reused.size());
    reused.syllable_weight("a");
    CHECK(reused.load(dir + "/pinyin.msd"));
    CHECK(fresh.load(dir + "/pinyin.msd"));
    CHECK(spelled(reused.lookup("a")) == spelled(fresh.lookup("a")));
    CHECK(spelled(reused.lookup_jp("n")) == spelled(fresh.lookup_jp("n")));
    CHECK(spelled(reused.lookup_raw_prefix("a", 8)) == spelled(fresh.lookup_raw_prefix("a", 8)));
    CHECK(spelled(reused.lookup_raw_prefix("a", reused.size())) == spelled(fresh.lookup_raw_prefix("a", fresh.size())));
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

void correcting_english_stays_bounded(const Dictionary &english) {
    msime::Session session;
    session.set_english_dictionary(&english);
    msime::SessionOptions options = session.options();
    options.mode = msime::InputMode::English;
    session.set_options(options);
    for (char letter : std::string("hwllo")) session.input_letter(letter);
    CHECK(session.candidates().size() > 1);
    CHECK(english.remembered() <= Dictionary::kRememberedWords);
    CHECK(english.kept_under_initials() == english.words_with_prefix("h").size());
}

std::vector<int32_t> heaviest(std::vector<int32_t> weights, size_t limit) {
    std::sort(weights.begin(), weights.end(), std::greater<int32_t>());
    if (weights.size() > limit) weights.resize(limit);
    return weights;
}

std::vector<int32_t> weights_of(const std::vector<const WordItem *> &items) {
    std::vector<int32_t> out;
    for (const auto *item : items) out.push_back(item->weight);
    return out;
}

void prefixes_match_a_plain_scan(const Dictionary &pinyin, const Dictionary &english) {
    for (const Dictionary *dictionary : {&pinyin, &english}) {
        const auto every = dictionary->words_with_prefix("");
        CHECK(every.size() == dictionary->size());
        for (const std::string prefix : {"a", "s", "zh", "comp"}) {
            std::vector<int32_t> expected;
            for (const auto &item : every) {
                if (item.key.compare(0, prefix.size(), prefix) == 0) expected.push_back(item.weight);
            }
            CHECK(weights_of(dictionary->lookup_raw_prefix(prefix, 24)) == heaviest(expected, 24));
        }
    }
}

void nine_key_matches_a_plain_scan(const Dictionary &english) {
    msime::T9Index index;
    const auto every = english.words_with_prefix("");
    for (const std::string digits : {"2", "7", "43", "843", "4663"}) {
        using Rank = std::pair<bool, int32_t>;
        const auto rank = [&](const WordItem &item) {
            return Rank{item.key.size() == digits.size() && item.weight > 0, item.weight};
        };
        std::vector<Rank> expected;
        for (const auto &item : every) {
            std::string code;
            for (char letter : item.key) {
                if (letter < 'a' || letter > 'z') break;
                code.push_back(msime::grid_code_of(msime::KeyGrid::NineKey, letter));
            }
            if (code.size() == item.key.size() && code.compare(0, digits.size(), digits) == 0) {
                expected.push_back(rank(item));
            }
        }
        std::sort(expected.begin(), expected.end(), std::greater<Rank>());
        if (expected.size() > 6) expected.resize(6);
        const auto input = msime::grid_input(msime::KeyGrid::NineKey, digits, digits);
        std::vector<Rank> found;
        for (const auto *item : index.matches(english, msime::KeyGrid::NineKey, input, 6)) found.push_back(rank(*item));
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
    CHECK(english.load(dir + "/english.msd"));
    loading_again_forgets_the_previous_file(dir);
    correcting_english_stays_bounded(english);
    misses_stay_bounded(pinyin);
    looking_up_stays_bounded_and_unchanged(pinyin, fresh);
    english_initials_survive_the_cap(english);
    typing_stays_bounded(pinyin, english);
    prefixes_match_a_plain_scan(pinyin, english);
    nine_key_matches_a_plain_scan(english);
    return report();
}
