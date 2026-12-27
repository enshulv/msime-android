#include "support.h"

#include "msime/kana.h"

#include <utility>
#include <vector>

static std::string kana_of(const std::string &keys) {
    const msime::RomajiResult result = msime::romaji_to_hiragana(keys);
    return result.kana + (result.pending.empty() ? "" : "+" + result.pending);
}

int main() {
    const std::vector<std::pair<const char *, const char *>> readings = {
        {"toukyou", "とうきょう"},    {"TouKyou", "とうきょう"}, {"コーヒー", "こーひー"}, {"ko-hi-", "こーひー"},
        {"とうきょう", "とうきょう"}, {"hon", "ほん"},           {"ヴぁ", "ゔぁ"},
    };
    for (const auto &[typed, reading] : readings) CHECK(msime::hiragana_reading(typed).value_or("?") == reading);
    for (const char *unreadable : {"", "q1", "東京", "kaw", "はし1", "ha shi"}) {
        CHECK(!msime::hiragana_reading(unreadable));
    }
    const std::pair<const char *, const char *> cases[] = {
        {"a", "あ"},
        {"wo", "を"},
        {"ga", "が"},
        {"po", "ぽ"},
        {"shi", "し"},
        {"si", "し"},
        {"chi", "ち"},
        {"ti", "ち"},
        {"tsu", "つ"},
        {"tu", "つ"},
        {"fu", "ふ"},
        {"hu", "ふ"},
        {"ji", "じ"},
        {"zi", "じ"},
        {"kya", "きゃ"},
        {"gyi", "ぎぃ"},
        {"rye", "りぇ"},
        {"vya", "ゔゃ"},
        {"fyu", "ふゅ"},
        {"thi", "てぃ"},
        {"dhu", "でゅ"},
        {"tha", "てゃ"},
        {"sha", "しゃ"},
        {"sya", "しゃ"},
        {"ja", "じゃ"},
        {"jya", "じゃ"},
        {"zya", "じゃ"},
        {"cha", "ちゃ"},
        {"tya", "ちゃ"},
        {"cya", "ちゃ"},
        {"she", "しぇ"},
        {"che", "ちぇ"},
        {"je", "じぇ"},
        {"syi", "しぃ"},
        {"zyi", "じぃ"},
        {"jyi", "じぃ"},
        {"tyi", "ちぃ"},
        {"cyi", "ちぃ"},
        {"kwa", "くぁ"},
        {"gwi", "ぐぃ"},
        {"swu", "すぅ"},
        {"zwe", "ずぇ"},
        {"two", "とぉ"},
        {"dwa", "どぁ"},
        {"fa", "ふぁ"},
        {"fi", "ふぃ"},
        {"fe", "ふぇ"},
        {"fo", "ふぉ"},
        {"va", "ゔぁ"},
        {"vu", "ゔ"},
        {"vo", "ゔぉ"},
        {"tsa", "つぁ"},
        {"tso", "つぉ"},
        {"hwa", "ふぁ"},
        {"hwo", "ふぉ"},
        {"wi", "うぃ"},
        {"we", "うぇ"},
        {"wha", "うぁ"},
        {"who", "うぉ"},
        {"ye", "いぇ"},
        {"wyi", "ゐ"},
        {"wye", "ゑ"},
        {"dhi", "でぃ"},
        {"twu", "とぅ"},
        {"dwu", "どぅ"},
        {"t'i", "てぃ"},
        {"d'i", "でぃ"},
        {"t'yu", "てゅ"},
        {"d'yu", "でゅ"},
        {"t'u", "とぅ"},
        {"d'u", "どぅ"},
        {"xa", "ぁ"},
        {"li", "ぃ"},
        {"xya", "ゃ"},
        {"lyi", "ぃ"},
        {"xye", "ぇ"},
        {"lwa", "ゎ"},
        {"xka", "ゕ"},
        {"lke", "ゖ"},
        {"xtu", "っ"},
        {"ltu", "っ"},
        {"xtsu", "っ"},
        {"ltsu", "っ"},
        {"ca", "か"},
        {"ci", "し"},
        {"cu", "く"},
        {"ce", "せ"},
        {"co", "こ"},
        {"qa", "くぁ"},
        {"qi", "くぃ"},
        {"qu", "く"},
        {"qe", "くぇ"},
        {"qo", "くぉ"},
        {"wu", "う"},
        {"whu", "う"},
        {"whi", "うぃ"},
        {"whe", "うぇ"},
        {"hwyu", "ふゅ"},
        {"-", "ー"},
        {"ko-hi-", "こーひー"},
        {"n", "ん"},
        {"nna", "んな"},
        {"nnya", "んにゃ"},
        {"nn", "ん"},
        {"nnk", "ん+k"},
        {"n'", "ん"},
        {"xn", "ん"},
        {"nk", "ん+k"},
        {"n-", "んー"},
        {"nya", "にゃ"},
        {"ny", "+ny"},
        {"konnnichiha", "こんにちは"},
        {"konnichiha", "こんにちは"},
        {"kin'en", "きんえん"},
        {"gakkou", "がっこう"},
        {"matcha", "まっちゃ"},
        {"kaw", "か+w"},
        {"k", "+k"},
        {"kk", "っ+k"},
        {"nihong", "にほん+g"},
        {"xyz", "+xyz"},
        {"kaxa", "かぁ"},
        {"KoNNiChiHa", "こんにちは"},
        {"'ka", "か"},
        {"shin'you", "しんよう"},
    };
    for (const auto &[keys, expected] : cases) {
        const std::string actual = kana_of(keys);
        if (actual != expected) {
            std::printf("romaji %s: got %s, want %s\n", keys, actual.c_str(), expected);
            CHECK(false);
        }
    }

    CHECK(msime::hiragana_to_katakana("こんにちはっゔー") == "コンニチハッヴー");
    CHECK(msime::hiragana_to_halfwidth_katakana("がぱっゃー、") == "ｶﾞﾊﾟｯｬｰ､");

    {
        const auto parts = msime::parse_romaji("ka'mi");
        CHECK(parts.size() == 2 && parts[0].boundary && parts[0].begin == 0 && parts[0].end == 3);
        CHECK(parts.size() == 2 && !parts[1].boundary && parts[1].begin == 3 && parts[1].end == 5);
        for (const auto &part : msime::parse_romaji("kin'en")) CHECK(!part.boundary);
    }

    {
        const auto expansions = msime::kana_starting_with("g");
        auto has = [&](const std::string &kana) {
            for (const auto &item : expansions) {
                if (item == kana) return true;
            }
            return false;
        };
        CHECK(has("が") && has("ご") && has("ぎゃ") && has("ぐぁ"));
        CHECK(!has("か"));
    }

    const std::string alphabet = "abcdefghijklmnopqrstuvwxyz'-;1 ";
    unsigned state = 7;
    for (int round = 0; round < 20000; ++round) {
        std::string keys;
        state = state * 1103515245u + 12345u;
        const int length = static_cast<int>((state >> 8) % 12);
        for (int i = 0; i < length; ++i) {
            state = state * 1103515245u + 12345u;
            keys += alphabet[(state >> 16) % alphabet.size()];
        }
        size_t at = 0;
        for (const auto &part : msime::parse_romaji(keys)) {
            CHECK(part.begin == at);
            CHECK(part.end > part.begin && part.end <= keys.size());
            at = part.end;
        }
        CHECK(at == keys.size() || keys.find_first_not_of('\'') == std::string::npos);
    }
    return report();
}
