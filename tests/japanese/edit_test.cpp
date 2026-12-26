#include "support.h"

#include "msime/kana.h"

static std::string reading(const std::string &keys) {
    std::string out;
    for (const auto &part : msime::parse_romaji(keys)) out += part.pending ? part.spelling : part.kana;
    return out;
}

int main() {
    CHECK(msime::kana_unit_count("sya") == 2);
    CHECK(msime::kana_unit_count("kaw") == 2);
    CHECK(msime::kana_unit_count("kan") == 2);

    CHECK(reading(msime::erase_kana_unit("sya", 1)) == "し");
    CHECK(reading(msime::erase_kana_unit("sya", 0)) == "ゃ");
    CHECK(reading(msime::erase_kana_unit("nka", 1)) == "ん");
    CHECK(msime::erase_kana_unit("nka", 0) == "ka");
    CHECK(msime::erase_kana_unit("kaw", 1) == "ka");
    CHECK(reading(msime::erase_kana_unit("kka", 1)) == "っ");
    CHECK(reading(msime::erase_kana_unit("kanda", 2)) == "かん");
    CHECK(reading(msime::erase_kana_unit("kankya", 2)) == "かんゃ");
    CHECK(msime::erase_kana_unit("sya", 9) == "sya");

    const msime::KanaSplit middle = msime::split_kana("sya", 1);
    CHECK(reading(middle.keys) == "しゃ");
    CHECK(reading(middle.keys.substr(0, middle.offset)) == "し");
    CHECK(reading(middle.keys.substr(middle.offset)) == "ゃ");
    const msime::KanaSplit boundary = msime::split_kana("syaka", 2);
    CHECK(boundary.keys == "syaka" && boundary.offset == 3);
    CHECK(msime::split_kana("ka", 5).offset == 2);
    CHECK(msime::split_kana("ka", 0).offset == 0);
    CHECK(msime::split_kana("'ck", 1).offset == 2);

    unsigned state = 99;
    const std::string alphabet = "aiueokstnhmyrwgzdbpx'-c";
    for (int round = 0; round < 5000; ++round) {
        std::string keys;
        state = state * 1103515245u + 12345u;
        const int length = 1 + static_cast<int>((state >> 8) % 10);
        for (int i = 0; i < length; ++i) {
            state = state * 1103515245u + 12345u;
            keys += alphabet[(state >> 16) % alphabet.size()];
        }
        const size_t units = msime::kana_unit_count(keys);
        if (units == 0) continue;
        state = state * 1103515245u + 12345u;
        const size_t at = (state >> 8) % units;
        const std::string before = reading(keys);
        const auto parts = msime::parse_romaji(keys);
        if (!parts.back().pending) CHECK(msime::kana_unit_count(msime::erase_kana_unit(keys, at)) == units - 1);
        const msime::KanaSplit split = msime::split_kana(keys, at);
        CHECK(reading(split.keys) == before);
        CHECK(msime::kana_unit_count(split.keys.substr(0, split.offset)) == at);
    }
    return report();
}
