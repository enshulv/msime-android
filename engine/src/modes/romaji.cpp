#include "msime/modes/japanese.h"

#include "msime/utf8.h"

#include <unordered_map>
#include <vector>

namespace msime {

namespace {

const std::unordered_map<std::string, std::string> &romaji_table() {
    static const std::unordered_map<std::string, std::string> table = {
        {"a", "あ"},     {"i", "い"},     {"u", "う"},     {"e", "え"},     {"o", "お"},     {"ka", "か"},
        {"ki", "き"},    {"ku", "く"},    {"ke", "け"},    {"ko", "こ"},    {"sa", "さ"},    {"shi", "し"},
        {"si", "し"},    {"su", "す"},    {"se", "せ"},    {"so", "そ"},    {"ta", "た"},    {"chi", "ち"},
        {"ti", "ち"},    {"tsu", "つ"},   {"tu", "つ"},    {"te", "て"},    {"to", "と"},    {"na", "な"},
        {"ni", "に"},    {"nu", "ぬ"},    {"ne", "ね"},    {"no", "の"},    {"ha", "は"},    {"hi", "ひ"},
        {"fu", "ふ"},    {"hu", "ふ"},    {"he", "へ"},    {"ho", "ほ"},    {"ma", "ま"},    {"mi", "み"},
        {"mu", "む"},    {"me", "め"},    {"mo", "も"},    {"ya", "や"},    {"yu", "ゆ"},    {"yo", "よ"},
        {"ra", "ら"},    {"ri", "り"},    {"ru", "る"},    {"re", "れ"},    {"ro", "ろ"},    {"wa", "わ"},
        {"wo", "を"},    {"wi", "ゐ"},    {"we", "ゑ"},    {"ga", "が"},    {"gi", "ぎ"},    {"gu", "ぐ"},
        {"ge", "げ"},    {"go", "ご"},    {"za", "ざ"},    {"ji", "じ"},    {"zi", "じ"},    {"zu", "ず"},
        {"ze", "ぜ"},    {"zo", "ぞ"},    {"da", "だ"},    {"di", "ぢ"},    {"du", "づ"},    {"de", "で"},
        {"do", "ど"},    {"ba", "ば"},    {"bi", "び"},    {"bu", "ぶ"},    {"be", "べ"},    {"bo", "ぼ"},
        {"pa", "ぱ"},    {"pi", "ぴ"},    {"pu", "ぷ"},    {"pe", "ぺ"},    {"po", "ぽ"},    {"kya", "きゃ"},
        {"kyu", "きゅ"}, {"kyo", "きょ"}, {"sha", "しゃ"}, {"shu", "しゅ"}, {"sho", "しょ"}, {"sya", "しゃ"},
        {"syu", "しゅ"}, {"syo", "しょ"}, {"cha", "ちゃ"}, {"chu", "ちゅ"}, {"cho", "ちょ"}, {"tya", "ちゃ"},
        {"tyu", "ちゅ"}, {"tyo", "ちょ"}, {"nya", "にゃ"}, {"nyu", "にゅ"}, {"nyo", "にょ"}, {"hya", "ひゃ"},
        {"hyu", "ひゅ"}, {"hyo", "ひょ"}, {"mya", "みゃ"}, {"myu", "みゅ"}, {"myo", "みょ"}, {"rya", "りゃ"},
        {"ryu", "りゅ"}, {"ryo", "りょ"}, {"gya", "ぎゃ"}, {"gyu", "ぎゅ"}, {"gyo", "ぎょ"}, {"ja", "じゃ"},
        {"ju", "じゅ"},  {"jo", "じょ"},  {"jya", "じゃ"}, {"jyu", "じゅ"}, {"jyo", "じょ"}, {"bya", "びゃ"},
        {"byu", "びゅ"}, {"byo", "びょ"}, {"pya", "ぴゃ"}, {"pyu", "ぴゅ"}, {"pyo", "ぴょ"}, {"fa", "ふぁ"},
        {"fi", "ふぃ"},  {"fe", "ふぇ"},  {"fo", "ふぉ"},  {"va", "ゔぁ"},  {"vi", "ゔぃ"},  {"vu", "ゔ"},
        {"ve", "ゔぇ"},  {"vo", "ゔぉ"},  {"xa", "ぁ"},    {"xi", "ぃ"},    {"xu", "ぅ"},    {"xe", "ぇ"},
        {"xo", "ぉ"},    {"xtu", "っ"},   {"xya", "ゃ"},   {"xyu", "ゅ"},   {"xyo", "ょ"},   {"xwa", "ゎ"},
        {"la", "ぁ"},    {"li", "ぃ"},    {"lu", "ぅ"},    {"le", "ぇ"},    {"lo", "ぉ"},    {"ltu", "っ"},
        {"lya", "ゃ"},   {"lyu", "ゅ"},   {"lyo", "ょ"},   {"-", "ー"},
    };
    return table;
}

bool can_start_syllable(const std::string &text) {
    const auto &table = romaji_table();
    for (const auto &entry : table) {
        if (starts_with(entry.first, text)) return true;
    }
    return text == "n" || text == "nn";
}

bool is_vowel(char ch) {
    return ch == 'a' || ch == 'i' || ch == 'u' || ch == 'e' || ch == 'o';
}

} // namespace

RomajiResult romaji_to_hiragana(const std::string &input) {
    RomajiResult result;
    const auto &table = romaji_table();
    std::string lower = to_lower_ascii(input);
    size_t pos = 0;
    while (pos < lower.size()) {
        char ch = lower[pos];
        // Double consonant -> small tsu.
        if (pos + 1 < lower.size() && ch == lower[pos + 1] && ch != 'n' && ch != 'a' && ch != 'i' && ch != 'u' &&
            ch != 'e' && ch != 'o') {
            result.kana += "っ";
            ++pos;
            continue;
        }
        // Syllable-final n.
        if (ch == 'n') {
            if (pos + 1 == lower.size()) {
                result.kana += "ん";
                pos++;
                continue;
            }
            char next = lower[pos + 1];
            if (next == '\'') {
                result.kana += "ん";
                pos += 2;
                continue;
            }
            if (next == 'n') {
                result.kana += "ん";
                pos++;
                continue;
            }
            if (!is_vowel(next) && next != 'y') {
                result.kana += "ん";
                pos++;
                continue;
            }
        }
        // Longest match: 3 then 2 then 1 characters.
        bool matched = false;
        for (size_t len = 3; len >= 1; --len) {
            if (pos + len > lower.size()) continue;
            std::string piece = lower.substr(pos, len);
            auto found = table.find(piece);
            if (found != table.end()) {
                result.kana += found->second;
                pos += len;
                matched = true;
                break;
            }
        }
        if (matched) continue;
        // Check whether the rest is an unfinished syllable.
        std::string rest = lower.substr(pos);
        if (rest.size() <= 3 && can_start_syllable(rest)) {
            result.pending = rest;
            break;
        }
        // Unknown character: keep as pending/literal.
        result.pending = rest;
        break;
    }
    return result;
}

std::string hiragana_to_katakana(const std::string &hiragana) {
    std::u32string cps = utf8_to_utf32(hiragana);
    for (auto &cp : cps) {
        if (cp >= 0x3041 && cp <= 0x3096) cp += 0x60;
    }
    return utf32_to_utf8(cps);
}

} // namespace msime
