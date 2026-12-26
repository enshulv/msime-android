#include "msime/kana.h"

#include "msime/utf8.h"

#include <algorithm>
#include <unordered_map>

namespace msime {

namespace {

constexpr size_t kLongestSpelling = 4;
constexpr std::string_view kVowels = "aiueo";

using Table = std::unordered_map<std::string, std::string>;

void add_row(Table &table, const std::string &prefix, const char *a, const char *i, const char *u, const char *e,
             const char *o) {
    const char *const kana[] = {a, i, u, e, o};
    for (size_t vowel = 0; vowel < kVowels.size(); ++vowel) table[prefix + kVowels[vowel]] = kana[vowel];
}

Table build_table() {
    Table table;
    add_row(table, "", "あ", "い", "う", "え", "お");
    add_row(table, "k", "か", "き", "く", "け", "こ");
    add_row(table, "s", "さ", "し", "す", "せ", "そ");
    add_row(table, "t", "た", "ち", "つ", "て", "と");
    add_row(table, "n", "な", "に", "ぬ", "ね", "の");
    add_row(table, "h", "は", "ひ", "ふ", "へ", "ほ");
    add_row(table, "m", "ま", "み", "む", "め", "も");
    add_row(table, "r", "ら", "り", "る", "れ", "ろ");
    add_row(table, "g", "が", "ぎ", "ぐ", "げ", "ご");
    add_row(table, "z", "ざ", "じ", "ず", "ぜ", "ぞ");
    add_row(table, "d", "だ", "ぢ", "づ", "で", "ど");
    add_row(table, "b", "ば", "び", "ぶ", "べ", "ぼ");
    add_row(table, "p", "ぱ", "ぴ", "ぷ", "ぺ", "ぽ");

    const std::pair<const char *, const char *> glides[] = {
        {"ky", "き"}, {"gy", "ぎ"}, {"sy", "し"}, {"jy", "じ"}, {"ty", "ち"}, {"dy", "ぢ"}, {"ny", "に"}, {"hy", "ひ"},
        {"by", "び"}, {"py", "ぴ"}, {"my", "み"}, {"ry", "り"}, {"vy", "ゔ"}, {"fy", "ふ"}, {"th", "て"}, {"dh", "で"},
    };
    for (const auto &[prefix, head] : glides) {
        const std::string base = head;
        add_row(table, prefix, "ゃ", "ぃ", "ゅ", "ぇ", "ょ");
        for (char vowel : kVowels) table[prefix + std::string(1, vowel)].insert(0, base);
    }

    const std::pair<const char *, const char *> rounded[] = {
        {"kw", "く"}, {"gw", "ぐ"}, {"sw", "す"}, {"zw", "ず"}, {"tw", "と"}, {"dw", "ど"},
    };
    for (const auto &[prefix, head] : rounded) {
        const std::string base = head;
        add_row(table, prefix, "ぁ", "ぃ", "ぅ", "ぇ", "ぉ");
        for (char vowel : kVowels) table[prefix + std::string(1, vowel)].insert(0, base);
    }

    for (char vowel : std::string_view("aueo")) {
        const std::string glide(1, vowel);
        const std::string s = table.at("sy" + glide);
        const std::string j = table.at("jy" + glide);
        const std::string c = table.at("ty" + glide);
        table["sh" + glide] = s;
        table["j" + glide] = j;
        table["zy" + glide] = j;
        table["ch" + glide] = c;
        table["cy" + glide] = c;
    }

    const std::pair<const char *, const char *> single[] = {
        {"shi", "し"},    {"chi", "ち"},   {"tsu", "つ"},   {"fu", "ふ"},    {"ji", "じ"},     {"zyi", "じぃ"},
        {"cyi", "ちぃ"},  {"ya", "や"},    {"yu", "ゆ"},    {"yo", "よ"},    {"wa", "わ"},     {"wo", "を"},
        {"fa", "ふぁ"},   {"fi", "ふぃ"},  {"fe", "ふぇ"},  {"fo", "ふぉ"},  {"va", "ゔぁ"},   {"vi", "ゔぃ"},
        {"vu", "ゔ"},     {"ve", "ゔぇ"},  {"vo", "ゔぉ"},  {"tsa", "つぁ"}, {"tsi", "つぃ"},  {"tse", "つぇ"},
        {"tso", "つぉ"},  {"hwa", "ふぁ"}, {"hwi", "ふぃ"}, {"hwe", "ふぇ"}, {"hwo", "ふぉ"},  {"wi", "うぃ"},
        {"we", "うぇ"},   {"wha", "うぁ"}, {"who", "うぉ"}, {"ye", "いぇ"},  {"wyi", "ゐ"},    {"wye", "ゑ"},
        {"twu", "とぅ"},  {"dwu", "どぅ"}, {"t'i", "てぃ"}, {"d'i", "でぃ"}, {"t'yu", "てゅ"}, {"d'yu", "でゅ"},
        {"t'u", "とぅ"},  {"d'u", "どぅ"}, {"xka", "ゕ"},   {"xke", "ゖ"},   {"lka", "ゕ"},    {"lke", "ゖ"},
        {"xtu", "っ"},    {"ltu", "っ"},   {"xtsu", "っ"},  {"ltsu", "っ"},  {"ca", "か"},     {"ci", "し"},
        {"cu", "く"},     {"ce", "せ"},    {"co", "こ"},    {"qa", "くぁ"},  {"qi", "くぃ"},   {"qu", "く"},
        {"qe", "くぇ"},   {"qo", "くぉ"},  {"wu", "う"},    {"whu", "う"},   {"whi", "うぃ"},  {"whe", "うぇ"},
        {"hwyu", "ふゅ"}, {"xn", "ん"},    {"-", "ー"},
    };
    for (const auto &[spelling, kana] : single) table[spelling] = kana;

    const std::pair<const char *, const char *> small[] = {
        {"a", "ぁ"},  {"i", "ぃ"},  {"u", "ぅ"},  {"e", "ぇ"},  {"o", "ぉ"},  {"ya", "ゃ"},
        {"yi", "ぃ"}, {"yu", "ゅ"}, {"ye", "ぇ"}, {"yo", "ょ"}, {"wa", "ゎ"},
    };
    for (const auto &[suffix, kana] : small) {
        table["x" + std::string(suffix)] = kana;
        table["l" + std::string(suffix)] = kana;
    }
    return table;
}

const Table &romaji_table() {
    static const Table table = build_table();
    return table;
}

bool is_vowel(char ch) {
    return kVowels.find(ch) != std::string_view::npos;
}

bool is_consonant(char ch) {
    return ch >= 'a' && ch <= 'z' && !is_vowel(ch);
}

struct Step {
    std::string kana;
    size_t length = 0;
};

Step next_step(const std::string &keys, size_t pos) {
    const char ch = keys[pos];
    const char next = pos + 1 < keys.size() ? keys[pos + 1] : '\0';
    if (ch == 'n') {
        if (next == '\0') return {"ん", 1};
        if (next == '\'') return {"ん", 2};
        if (next == 'n') {
            const char third = pos + 2 < keys.size() ? keys[pos + 2] : '\0';
            return {"ん", is_vowel(third) || third == 'y' ? size_t{1} : size_t{2}};
        }
        if (!is_vowel(next) && next != 'y') return {"ん", 1};
    } else if ((is_consonant(ch) && ch == next) || keys.compare(pos, 3, "tch") == 0) {
        return {"っ", 1};
    }
    for (size_t length = std::min(kLongestSpelling, keys.size() - pos); length > 0; --length) {
        const auto found = romaji_table().find(keys.substr(pos, length));
        if (found != romaji_table().end()) return {found->second, length};
    }
    return {};
}

std::vector<std::string> split_characters(const std::string &text) {
    std::vector<std::string> out;
    for (char32_t cp : utf8_to_utf32(text)) out.push_back(utf32_to_utf8(std::u32string(1, cp)));
    return out;
}

std::vector<std::string> units_of(const KanaSyllable &syllable) {
    return split_characters(syllable.pending ? syllable.spelling : syllable.kana);
}

std::vector<std::string> units_of(std::string_view keys) {
    std::vector<std::string> out;
    for (const auto &syllable : parse_romaji(keys)) {
        for (auto &unit : units_of(syllable)) out.push_back(std::move(unit));
    }
    return out;
}

Table build_spellings() {
    Table out = {
        {"し", "shi"}, {"ち", "chi"}, {"つ", "tsu"}, {"ふ", "fu"},  {"じ", "ji"},  {"っ", "xtu"}, {"ぁ", "xa"},
        {"ぃ", "xi"},  {"ぅ", "xu"},  {"ぇ", "xe"},  {"ぉ", "xo"},  {"ゃ", "xya"}, {"ゅ", "xyu"}, {"ょ", "xyo"},
        {"ゎ", "xwa"}, {"ゕ", "xka"}, {"ゖ", "xke"}, {"う", "u"},   {"く", "ku"},  {"か", "ka"},  {"こ", "ko"},
        {"せ", "se"},  {"ん", "xn"},  {"ゔ", "vu"},  {"ゐ", "wyi"}, {"ゑ", "wye"}, {"ー", "-"},
    };
    for (const auto &[spelling, kana] : romaji_table()) {
        if (utf8_char_count(kana) == 1 && spelling.find('\'') == std::string::npos) out.emplace(kana, spelling);
    }
    return out;
}

const Table &spelling_table() {
    static const Table table = build_spellings();
    return table;
}

std::string spell(const std::vector<std::string> &units) {
    const Table &spellings = spelling_table();
    std::string out;
    for (const auto &unit : units) {
        const auto found = spellings.find(unit);
        out += found == spellings.end() ? unit : found->second;
    }
    return out;
}

struct Piece {
    std::string spelling;
    std::vector<std::string> units;
    bool pending = false;
    bool respell = false;
};

std::string join_pieces(const std::vector<Piece> &pieces) {
    std::string out;
    for (const auto &piece : pieces) out += piece.respell ? spell(piece.units) : piece.spelling;
    return out;
}

std::string respell_until_it_reads(std::vector<Piece> pieces, size_t around) {
    std::vector<std::string> wanted;
    for (const auto &piece : pieces) wanted.insert(wanted.end(), piece.units.begin(), piece.units.end());
    std::string keys = join_pieces(pieces);
    for (size_t distance = 0; units_of(keys) != wanted && distance <= pieces.size(); ++distance) {
        if (distance < around) pieces[around - distance - 1].respell = true;
        if (around + distance < pieces.size()) pieces[around + distance].respell = true;
        keys = join_pieces(pieces);
    }
    return keys;
}

std::vector<Piece> pieces_of(std::string_view keys) {
    std::vector<Piece> pieces;
    for (const auto &syllable : parse_romaji(keys)) {
        pieces.push_back({std::string(keys.substr(syllable.begin, syllable.end - syllable.begin)), units_of(syllable),
                          syllable.pending});
    }
    return pieces;
}

} // namespace

std::string kana_spelling(std::string_view kana) {
    const auto found = spelling_table().find(std::string(kana));
    return found == spelling_table().end() ? std::string() : found->second;
}

std::vector<KanaSyllable> parse_romaji(std::string_view input) {
    const std::string keys = to_lower_ascii(input);
    std::vector<KanaSyllable> out;
    size_t begin = 0;
    size_t pos = 0;
    while (pos < keys.size()) {
        if (keys[pos] == '\'') {
            ++pos;
            if (!out.empty()) {
                out.back().boundary = true;
                out.back().end = begin = pos;
            }
            continue;
        }
        Step step = next_step(keys, pos);
        const bool pending = step.length == 0;
        if (pending) step.length = keys.size() - pos;
        const std::string spelled(input.substr(pos, step.length));
        pos += step.length;
        out.push_back({std::move(step.kana), spelled, begin, pos, pending, false});
        begin = pos;
    }
    return out;
}

RomajiResult romaji_to_hiragana(std::string_view keys) {
    RomajiResult result;
    for (const auto &syllable : parse_romaji(keys)) {
        if (syllable.pending)
            result.pending += to_lower_ascii(syllable.spelling);
        else
            result.kana += syllable.kana;
    }
    return result;
}

std::vector<std::string> kana_starting_with(std::string_view pending) {
    const std::string prefix = to_lower_ascii(pending);
    std::vector<std::string> out;
    if (prefix.empty()) return out;
    for (const auto &[spelling, kana] : romaji_table()) {
        if (starts_with(spelling, prefix)) out.push_back(kana);
    }
    if (starts_with("tch", prefix)) out.push_back("っ");
    std::sort(out.begin(), out.end());
    out.erase(std::unique(out.begin(), out.end()), out.end());
    return out;
}

size_t kana_unit_count(std::string_view keys) {
    return units_of(keys).size();
}

KanaSplit split_kana(std::string_view keys, size_t unit) {
    std::vector<Piece> pieces = pieces_of(keys);
    size_t before = 0;
    size_t index = 0;
    while (index < pieces.size() && before + pieces[index].units.size() <= unit) before += pieces[index++].units.size();
    if (index == pieces.size()) return {std::string(keys), keys.size()};
    if (pieces[index].pending) return {std::string(keys), keys.size() - (pieces[index].units.size() - (unit - before))};
    KanaSplit out{std::string(keys), 0};
    if (before < unit) {
        const auto cut = static_cast<std::ptrdiff_t>(unit - before);
        const std::vector<std::string> units = pieces[index].units;
        pieces[index] = Piece{{}, {units.begin() + cut, units.end()}, false, true};
        pieces.insert(pieces.begin() + static_cast<std::ptrdiff_t>(index),
                      Piece{{}, {units.begin(), units.begin() + cut}, false, true});
        out.keys = respell_until_it_reads(std::move(pieces), index + 1);
    }
    size_t counted = 0;
    for (const auto &syllable : parse_romaji(out.keys)) {
        counted += units_of(syllable).size();
        if (counted > unit) break;
        out.offset = syllable.end;
    }
    return out;
}

std::string erase_kana_unit(std::string_view keys, size_t unit) {
    std::vector<Piece> pieces = pieces_of(keys);
    size_t before = 0;
    for (size_t index = 0; index < pieces.size(); ++index) {
        Piece &piece = pieces[index];
        if (unit >= before + piece.units.size()) {
            before += piece.units.size();
            continue;
        }
        piece.units.erase(piece.units.begin() + static_cast<std::ptrdiff_t>(unit - before));
        piece.respell = true;
        const bool last = unit + 1 == kana_unit_count(keys);
        std::string out = respell_until_it_reads(std::move(pieces), index);
        const auto left = parse_romaji(out);
        if (last && !left.empty() && to_lower_ascii(left.back().spelling) == "n") out += 'n';
        return out;
    }
    return std::string(keys);
}

namespace {

std::optional<RomajiResult> read_typed(std::string_view typed) {
    std::u32string cps = utf8_to_utf32(std::string(typed));
    for (auto &cp : cps) {
        if (cp >= 0x30A1 && cp <= 0x30F6) cp -= 0x60;
    }
    if (cps.empty()) return std::nullopt;
    const auto kana = [](char32_t cp) { return (cp >= 0x3041 && cp <= 0x3096) || cp == 0x30FC; };
    if (std::all_of(cps.begin(), cps.end(), kana)) return RomajiResult{utf32_to_utf8(cps), {}};
    const auto spells = [](char32_t cp) {
        return cp < 0x80 && (is_ascii_letter(static_cast<char>(cp)) || cp == '-' || cp == '\'');
    };
    if (!std::all_of(cps.begin(), cps.end(), spells)) return std::nullopt;
    return romaji_to_hiragana(typed);
}

} // namespace

std::optional<std::string> hiragana_reading(std::string_view typed) {
    const std::optional<RomajiResult> read = read_typed(typed);
    if (!read) return std::nullopt;
    if (read->pending == "n") return read->kana + "ん";
    if (!read->pending.empty() || read->kana.empty()) return std::nullopt;
    return read->kana;
}

std::vector<std::string> hiragana_prefixes(std::string_view typed) {
    const std::optional<RomajiResult> read = read_typed(typed);
    if (!read) return {};
    if (read->pending.empty()) return read->kana.empty() ? std::vector<std::string>{} : std::vector{read->kana};
    std::vector<std::string> out = kana_starting_with(read->pending);
    for (std::string &next : out) next.insert(0, read->kana);
    return out;
}

std::string hiragana_to_katakana(const std::string &hiragana) {
    std::u32string cps = utf8_to_utf32(hiragana);
    for (auto &cp : cps) {
        if (cp >= 0x3041 && cp <= 0x3096) cp += 0x60;
    }
    return utf32_to_utf8(cps);
}

std::string hiragana_to_halfwidth_katakana(const std::string &hiragana) {
    static const Table table = [] {
        const char *full = "ァアィイゥウェエォオカキクケコサシスセソタチッツテトナニヌネノハヒフヘホマミムメモ"
                           "ャヤュユョヨラリルレロワヲンー、。「」・";
        const char *half = "ｧｱｨｲｩｳｪｴｫｵｶｷｸｹｺｻｼｽｾｿﾀﾁｯﾂﾃﾄﾅﾆﾇﾈﾉﾊﾋﾌﾍﾎﾏﾐﾑﾒﾓｬﾔｭﾕｮﾖﾗﾘﾙﾚﾛﾜｦﾝｰ､｡｢｣･";
        Table out = {
            {"ガ", "ｶﾞ"}, {"ギ", "ｷﾞ"}, {"グ", "ｸﾞ"}, {"ゲ", "ｹﾞ"}, {"ゴ", "ｺﾞ"}, {"ザ", "ｻﾞ"}, {"ジ", "ｼﾞ"},
            {"ズ", "ｽﾞ"}, {"ゼ", "ｾﾞ"}, {"ゾ", "ｿﾞ"}, {"ダ", "ﾀﾞ"}, {"ヂ", "ﾁﾞ"}, {"ヅ", "ﾂﾞ"}, {"デ", "ﾃﾞ"},
            {"ド", "ﾄﾞ"}, {"バ", "ﾊﾞ"}, {"ビ", "ﾋﾞ"}, {"ブ", "ﾌﾞ"}, {"ベ", "ﾍﾞ"}, {"ボ", "ﾎﾞ"}, {"パ", "ﾊﾟ"},
            {"ピ", "ﾋﾟ"}, {"プ", "ﾌﾟ"}, {"ペ", "ﾍﾟ"}, {"ポ", "ﾎﾟ"}, {"ヴ", "ｳﾞ"}, {"ヮ", "ﾜ"},  {"ヰ", "ｲ"},
            {"ヱ", "ｴ"},  {"ヵ", "ｶ"},  {"ヶ", "ｹ"},
        };
        const std::vector<std::string> from = split_characters(full);
        const std::vector<std::string> to = split_characters(half);
        for (size_t i = 0; i < from.size() && i < to.size(); ++i) out.emplace(from[i], to[i]);
        return out;
    }();
    std::string out;
    for (const auto &character : split_characters(hiragana_to_katakana(hiragana))) {
        const auto found = table.find(character);
        out += found == table.end() ? character : found->second;
    }
    return out;
}

} // namespace msime
