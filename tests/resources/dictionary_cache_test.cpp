#include "../support.h"
#include "msime/resources/dictionary.h"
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
    for (int round = 0; round < 200000; ++round) {
        const std::string key = random_letters(random, 6);
        const size_t before = used.remembered();
        used.trim();
        if (used.remembered() < before) ++drops;
        most = std::max(most, used.remembered());
        const auto &exact = used.lookup(key);
        const auto &initials = used.lookup_jp(key.substr(0, 3));
        const auto longer =
            round % 20 == 0 ? used.lookup_raw_prefix(key.substr(0, 2), 24) : std::vector<const WordItem *>{};
        if (round % 500 != 0) continue;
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
    for (int round = 0; round < 200000; ++round) {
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
    for (int key = 0; key < 4000; ++key) {
        if (key % 7 == 0) session.clear_composition();
        session.input_letter(char('a' + random() % 26));
        most = std::max({most, pinyin.remembered(), english.remembered()});
    }
    std::printf("typing remembered at most %zu\n", most);
    CHECK(most <= Dictionary::kRememberedWords + kOneQueryAdds);
}

} // namespace

int main(int argc, char **argv) {
    CHECK(argc > 1);
    const std::string dir = argv[1];
    Dictionary pinyin, english, fresh;
    CHECK(pinyin.load(dir + "/pinyin.msd"));
    CHECK(fresh.load(dir + "/pinyin.msd"));
    CHECK(english.load(dir + "/english.msd"));
    misses_stay_bounded(pinyin);
    looking_up_stays_bounded_and_unchanged(pinyin, fresh);
    typing_stays_bounded(pinyin, english);
    return report();
}
