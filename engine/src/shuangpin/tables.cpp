#include "msime/shuangpin/tables.h"

#include "msime/syllables.h"
#include "msime/utf8.h"

#include <algorithm>
#include <set>

namespace msime {

namespace {

const std::string &find_initial_by_code(const ShuangpinProfile &profile, std::string_view code) {
    static const std::string empty;
    for (const auto &pair : profile.initials) {
        if (pair.second == code) return pair.first;
    }
    return empty;
}

const std::string &find_zero_initial_by_code(const ShuangpinProfile &profile, std::string_view code) {
    static const std::string empty;
    for (const auto &pair : profile.zero_initials) {
        if (pair.second == code) return pair.first;
    }
    return empty;
}

bool is_initial_letter(char ch) {
    return std::string("bpmfdtnlgkhjqxrzcsyw").find(ch) != std::string::npos;
}

} // namespace

// Syllables the shuangpin decoder accepts (mirrors MSIME-Windows
// shuangpin_pinyin_set: intact list minus a few rare ones, plus "eng").
const std::set<std::string> &shuangpin_syllable_set() {
    static const std::set<std::string> set = [] {
        std::set<std::string> result;
        for (const auto &syllable : intact_syllables()) {
            if (is_jqxy_v_alias(syllable)) continue;
            result.insert(syllable);
        }
        result.insert("eng");
        for (const char *drop : {"chua", "den", "fiao", "lo", "lue", "nou", "nue", "nun", "zhei"}) {
            result.erase(drop);
        }
        return result;
    }();
    return set;
}

const ShuangpinProfile &shuangpin_profile(ShuangpinScheme scheme) {
    static const ShuangpinProfile xiaohe{
        "xiaohe",
        "小鹤双拼",
        {{"sh", "u"}, {"ch", "i"}, {"zh", "v"}},
        {{"a", "a"},   {"ai", "d"},  {"an", "j"},   {"ang", "h"}, {"ao", "c"},  {"e", "e"},    {"ei", "w"},
         {"en", "f"},  {"eng", "g"}, {"er", "r"},   {"o", "o"},   {"ou", "z"},  {"iu", "q"},   {"ei", "w"},
         {"uan", "r"}, {"ue", "t"},  {"ve", "t"},   {"un", "y"},  {"u", "u"},   {"i", "i"},    {"uo", "o"},
         {"ie", "p"},  {"ong", "s"}, {"iong", "s"}, {"uai", "k"}, {"ing", "k"}, {"uang", "l"}, {"iang", "l"},
         {"ua", "x"},  {"ia", "x"},  {"ui", "v"},   {"v", "v"},   {"in", "b"},  {"iao", "n"},  {"ian", "m"}},
        {{"a", "aa"},
         {"ai", "ai"},
         {"an", "an"},
         {"ao", "ao"},
         {"ang", "ah"},
         {"e", "ee"},
         {"ei", "ei"},
         {"en", "en"},
         {"eng", "eg"},
         {"er", "er"},
         {"o", "oo"},
         {"ou", "ou"}}};
    static const ShuangpinProfile ziranma{
        "ziranma",
        "自然码双拼",
        {{"sh", "u"}, {"ch", "i"}, {"zh", "v"}},
        {{"iu", "q"},  {"ia", "w"},   {"ua", "w"},  {"e", "e"},    {"uan", "r"},  {"ue", "t"}, {"ve", "t"},
         {"ing", "y"}, {"uai", "y"},  {"u", "u"},   {"i", "i"},    {"o", "o"},    {"uo", "o"}, {"un", "p"},
         {"a", "a"},   {"iong", "s"}, {"ong", "s"}, {"iang", "d"}, {"uang", "d"}, {"en", "f"}, {"eng", "g"},
         {"ang", "h"}, {"an", "j"},   {"ao", "k"},  {"ai", "l"},   {"ei", "z"},   {"ie", "x"}, {"iao", "c"},
         {"ui", "v"},  {"v", "v"},    {"ou", "b"},  {"in", "n"},   {"ian", "m"}},
        {{"a", "aa"},
         {"ai", "ai"},
         {"an", "an"},
         {"ao", "ao"},
         {"ang", "ah"},
         {"e", "ee"},
         {"ei", "ei"},
         {"en", "en"},
         {"eng", "eg"},
         {"er", "er"},
         {"o", "oo"},
         {"ou", "ou"}}};
    static const ShuangpinProfile shoudao{
        "shoudao",
        "首道双拼",
        {{"sh", "e"}, {"ch", "i"}, {"zh", "v"}},
        {{"iu", "q"},  {"ua", "w"},  {"e", "e"},   {"ie", "r"},  {"uan", "t"},  {"ang", "y"},  {"u", "u"},
         {"i", "i"},   {"o", "o"},   {"uo", "o"},  {"iao", "p"}, {"a", "a"},    {"ou", "s"},   {"ao", "d"},
         {"eng", "f"}, {"uai", "g"}, {"ing", "g"}, {"ong", "h"}, {"iong", "h"}, {"an", "j"},   {"en", "k"},
         {"ia", "k"},  {"ai", "l"},  {"ue", "l"},  {"ve", "b"},  {"un", "z"},   {"iang", "x"}, {"uang", "x"},
         {"in", "c"},  {"v", "v"},   {"ui", "v"},  {"ian", "n"}, {"ei", "m"}},
        {{"a", "aa"},
         {"ai", "ai"},
         {"an", "an"},
         {"ao", "ao"},
         {"ang", "ay"},
         {"e", "ue"},
         {"ei", "ui"},
         {"en", "en"},
         {"eng", "uf"},
         {"er", "er"},
         {"o", "oo"},
         {"ou", "ou"}}};
    static const ShuangpinProfile microsoft{
        "microsoft",
        "微软双拼",
        {{"sh", "u"}, {"ch", "i"}, {"zh", "v"}},
        {{"iu", "q"},  {"ia", "w"},   {"ua", "w"},  {"e", "e"},    {"uan", "r"},  {"ue", "t"}, {"ve", "v"},
         {"uai", "y"}, {"v", "y"},    {"u", "u"},   {"i", "i"},    {"o", "o"},    {"uo", "o"}, {"un", "p"},
         {"a", "a"},   {"iong", "s"}, {"ong", "s"}, {"iang", "d"}, {"uang", "d"}, {"en", "f"}, {"eng", "g"},
         {"ang", "h"}, {"an", "j"},   {"ao", "k"},  {"ai", "l"},   {"ing", ";"},  {"ei", "z"}, {"ie", "x"},
         {"iao", "c"}, {"ui", "v"},   {"ou", "b"},  {"in", "n"},   {"ian", "m"}},
        {{"a", "oa"},
         {"ai", "ol"},
         {"an", "oj"},
         {"ang", "oh"},
         {"ao", "ok"},
         {"e", "oe"},
         {"ei", "oz"},
         {"en", "of"},
         {"eng", "og"},
         {"er", "or"},
         {"o", "oo"},
         {"ou", "ob"}}};
    static const ShuangpinProfile sogou = [] {
        ShuangpinProfile p = microsoft;
        p.name = "sogou";
        p.display_name = "搜狗双拼";
        p.finals["ve"] = "t";
        p.former_ve_key = "v";
        return p;
    }();
    static const ShuangpinProfile ziguang{
        "ziguang",
        "紫光双拼",
        {{"sh", "i"}, {"ch", "a"}, {"zh", "u"}},
        {{"ao", "q"},  {"en", "w"},  {"e", "e"},    {"an", "r"},   {"eng", "t"}, {"in", "y"},   {"uai", "y"},
         {"u", "u"},   {"i", "i"},   {"o", "o"},    {"uo", "o"},   {"ai", "p"},  {"a", "a"},    {"ang", "s"},
         {"ie", "d"},  {"ian", "f"}, {"iang", "g"}, {"uang", "g"}, {"ong", "h"}, {"iong", "h"}, {"iu", "j"},
         {"ei", "k"},  {"uan", "l"}, {"ing", ";"},  {"ou", "z"},   {"ia", "x"},  {"ua", "x"},   {"v", "v"},
         {"iao", "b"}, {"ui", "n"},  {"ue", "n"},   {"ve", "n"},   {"un", "m"}},
        {{"a", "oa"},
         {"ai", "op"},
         {"an", "or"},
         {"ang", "os"},
         {"ao", "oq"},
         {"e", "oe"},
         {"ei", "ok"},
         {"en", "ow"},
         {"eng", "ot"},
         {"er", "oj"},
         {"o", "oo"},
         {"ou", "oz"}}};
    static const ShuangpinProfile zhinengabc{
        "zhinengabc",
        "智能ABC双拼",
        {{"sh", "v"}, {"ch", "e"}, {"zh", "a"}},
        {{"ei", "q"},   {"ian", "w"}, {"e", "e"},   {"iu", "r"}, {"iang", "t"}, {"uang", "t"}, {"ing", "y"},
         {"u", "u"},    {"i", "i"},   {"o", "o"},   {"uo", "o"}, {"uan", "p"},  {"a", "a"},    {"ong", "s"},
         {"iong", "s"}, {"ia", "d"},  {"ua", "d"},  {"en", "f"}, {"eng", "g"},  {"ang", "h"},  {"an", "j"},
         {"ao", "k"},   {"ai", "l"},  {"iao", "z"}, {"ie", "x"}, {"in", "c"},   {"uai", "c"},  {"v", "v"},
         {"ou", "b"},   {"un", "n"},  {"ue", "m"},  {"ui", "m"}, {"ve", "m"}},
        {{"a", "oa"},
         {"ai", "ol"},
         {"an", "oj"},
         {"ang", "oh"},
         {"ao", "ok"},
         {"e", "oe"},
         {"ei", "oq"},
         {"en", "of"},
         {"eng", "og"},
         {"er", "or"},
         {"o", "oo"},
         {"ou", "ob"}}};
    static const ShuangpinProfile guobiao{
        "guobiao",
        "国标双拼",
        {{"sh", "u"}, {"ch", "i"}, {"zh", "v"}},
        {{"ia", "q"},  {"ua", "q"},   {"uan", "w"},  {"e", "e"},    {"en", "r"},  {"ie", "t"},  {"iu", "y"},
         {"uai", "y"}, {"u", "u"},    {"i", "i"},    {"o", "o"},    {"uo", "o"},  {"ou", "p"},  {"a", "a"},
         {"ong", "s"}, {"iong", "s"}, {"ian", "d"},  {"an", "f"},   {"ang", "g"}, {"eng", "h"}, {"ing", "j"},
         {"ai", "k"},  {"in", "l"},   {"un", "z"},   {"ue", "x"},   {"ve", "x"},  {"ao", "c"},  {"v", "v"},
         {"ui", "v"},  {"ei", "b"},   {"iang", "n"}, {"uang", "n"}, {"iao", "m"}},
        {{"a", "aa"},
         {"ai", "ak"},
         {"an", "af"},
         {"ang", "ag"},
         {"ao", "ac"},
         {"e", "ae"},
         {"ei", "ab"},
         {"en", "ar"},
         {"eng", "ah"},
         {"er", "al"},
         {"o", "ao"},
         {"ou", "ap"}}};
    static const ShuangpinProfile jiajia{
        "pinyinjiajia",
        "拼音加加双拼",
        {{"sh", "i"}, {"ch", "u"}, {"zh", "v"}},
        {{"ing", "q"}, {"ei", "w"}, {"e", "e"},   {"en", "r"},   {"eng", "t"},  {"ong", "y"}, {"iong", "y"},
         {"u", "u"},   {"i", "i"},  {"o", "o"},   {"uo", "o"},   {"ou", "p"},   {"a", "a"},   {"ai", "s"},
         {"ao", "d"},  {"an", "f"}, {"ang", "g"}, {"iang", "h"}, {"uang", "h"}, {"ian", "j"}, {"iao", "k"},
         {"in", "l"},  {"un", "z"}, {"ue", "x"},  {"ve", "x"},   {"uai", "x"},  {"uan", "c"}, {"ui", "v"},
         {"v", "v"},   {"ia", "b"}, {"ua", "b"},  {"iu", "n"},   {"ie", "m"}},
        {{"a", "aa"},
         {"ai", "as"},
         {"an", "af"},
         {"ang", "ag"},
         {"ao", "ad"},
         {"e", "ee"},
         {"ei", "ew"},
         {"en", "er"},
         {"eng", "et"},
         {"er", "eq"},
         {"o", "oo"},
         {"ou", "op"}}};
    switch (scheme) {
    case ShuangpinScheme::Xiaohe: return xiaohe;
    case ShuangpinScheme::Ziranma: return ziranma;
    case ShuangpinScheme::Shoudao: return shoudao;
    case ShuangpinScheme::Microsoft: return microsoft;
    case ShuangpinScheme::Sogou: return sogou;
    case ShuangpinScheme::Ziguang: return ziguang;
    case ShuangpinScheme::ZhinengAbc: return zhinengabc;
    case ShuangpinScheme::Guobiao: return guobiao;
    case ShuangpinScheme::Jiajia: return jiajia;
    }
    return xiaohe;
}

ShuangpinScheme shuangpin_scheme_from_name(std::string_view name) {
    if (name == "ziranma") return ShuangpinScheme::Ziranma;
    if (name == "shoudao") return ShuangpinScheme::Shoudao;
    if (name == "microsoft") return ShuangpinScheme::Microsoft;
    if (name == "sogou") return ShuangpinScheme::Sogou;
    if (name == "ziguang") return ShuangpinScheme::Ziguang;
    if (name == "zhinengabc") return ShuangpinScheme::ZhinengAbc;
    if (name == "guobiao") return ShuangpinScheme::Guobiao;
    if (name == "pinyinjiajia" || name == "jiajia") return ShuangpinScheme::Jiajia;
    return ShuangpinScheme::Xiaohe;
}

const char *shuangpin_scheme_name(ShuangpinScheme scheme) {
    return shuangpin_profile(scheme).name.c_str();
}
int shuangpin_scheme_count() {
    return 9;
}

std::string shuangpin_initial_of(const ShuangpinProfile &profile, char key) {
    const std::string code(1, key);
    const std::string &mapped = find_initial_by_code(profile, code);
    if (!mapped.empty()) return mapped;
    return is_initial_letter(key) && !profile.initials.count(code) ? code : std::string();
}

std::vector<std::string> shuangpin_zero_initials_on(const ShuangpinProfile &profile, char key) {
    std::vector<std::string> out;
    for (const auto &[syllable, code] : profile.zero_initials) {
        if (!code.empty() && code.front() == key) out.push_back(syllable);
    }
    std::sort(out.begin(), out.end());
    return out;
}

std::vector<std::string> shuangpin_decode_pair(const ShuangpinProfile &profile, std::string_view pair) {
    std::vector<std::string> result;
    if (pair.size() != 2) return result;

    // Zero-initial syllables are encoded as whole two-key codes.
    const std::string &zero = find_zero_initial_by_code(profile, pair);
    if (!zero.empty()) {
        result.push_back(zero);
        return result;
    }

    const std::string initial = shuangpin_initial_of(profile, pair[0]);
    if (initial.empty()) return result;
    std::vector<std::string> finals;
    for (const auto &entry : profile.finals) {
        if (entry.second == pair.substr(1, 1)) finals.push_back(entry.first);
    }
    std::sort(finals.begin(), finals.end());
    const auto &valid = shuangpin_syllable_set();
    std::string fallback;
    for (const auto &final_name : finals) {
        std::string normalized = final_name;
        if (final_name == "v" && (initial == "j" || initial == "q" || initial == "x" || initial == "y")) {
            normalized = "u";
        }
        std::string syllable = initial + normalized;
        if (valid.count(syllable)) {
            result.push_back(syllable);
        } else if (fallback.empty() && final_name == "ue" && (initial == "l" || initial == "n")) {
            std::string alt = initial + "ve";
            if (valid.count(alt)) fallback = alt;
        }
    }
    if (result.empty() && !fallback.empty()) result.push_back(fallback);
    if (result.empty() && (initial == "l" || initial == "n") && pair.substr(1, 1) == profile.former_ve_key) {
        result.push_back(initial + "ve");
    }
    std::sort(result.begin(), result.end());
    result.erase(std::unique(result.begin(), result.end()), result.end());
    return result;
}

std::string shuangpin_encode_syllable(const ShuangpinProfile &profile, const std::string &syllable) {
    for (const auto &entry : profile.zero_initials) {
        if (entry.first == syllable) return entry.second;
    }
    std::string initial;
    if (starts_with(syllable, "zh") || starts_with(syllable, "ch") || starts_with(syllable, "sh")) {
        initial = syllable.substr(0, 2);
    } else if (!syllable.empty() && is_initial_letter(syllable[0])) {
        initial = syllable.substr(0, 1);
    }
    std::string final_name = syllable.substr(initial.size());
    std::string initial_key = initial;
    auto found_initial = profile.initials.find(initial);
    if (found_initial != profile.initials.end()) initial_key = found_initial->second;
    if (final_name.empty()) {
        // "zhi"/"chi"/"shi"/"ri"/"zi"/"ci"/"si" style: the final is "i" (or empty).
        final_name = "i";
    }
    std::string final_key;
    auto exact = profile.finals.find(final_name);
    if (exact != profile.finals.end()) {
        final_key = exact->second;
    } else {
        // ve/ue alias
        if (final_name == "ve")
            exact = profile.finals.find("ue");
        else if (final_name == "ue")
            exact = profile.finals.find("ve");
        if (exact != profile.finals.end()) final_key = exact->second;
    }
    if (final_key.empty()) return {};
    return initial_key + final_key;
}

ShuangpinDecode shuangpin_decode(const ShuangpinProfile &profile, const std::string &input) {
    ShuangpinDecode out;
    std::string lower = to_lower_ascii(input);
    size_t pairs = lower.size() / 2;
    out.readings = {{}};
    for (size_t i = 0; i < pairs; ++i) {
        std::vector<std::string> options = shuangpin_decode_pair(profile, std::string_view(lower).substr(i * 2, 2));
        if (options.empty()) {
            out.readings.clear();
            break;
        }
        std::vector<std::vector<std::string>> next;
        for (const auto &prefix : out.readings) {
            for (const auto &option : options) {
                auto path = prefix;
                path.push_back(option);
                next.push_back(std::move(path));
            }
        }
        out.readings = std::move(next);
    }
    if (lower.size() % 2 == 1) {
        out.partial_key = lower.substr(lower.size() - 1);
        out.complete = false;
    } else {
        out.complete = true;
    }
    return out;
}

} // namespace msime
